#!/usr/bin/env python3
"""Append validated Q&A examples to data/train.jsonl from CLI, CSV, or interactive mode."""

from __future__ import annotations

import argparse
import csv
import json
import sys
from pathlib import Path
from typing import Any

if __package__ in (None, ""):
    sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from scripts.validate_dataset import load_config, validate_dataset_file, validate_record


def _conversation_fingerprint(record: dict[str, Any]) -> str:
    return json.dumps(
        [(m["role"], m["content"].strip()) for m in record["messages"] if m["role"] != "system"],
        ensure_ascii=False,
    )


def make_record(user_text: str, assistant_text: str, system_prompt: str | None = None) -> dict[str, Any]:
    """Create a chat record matching the project's messages JSONL schema."""
    messages: list[dict[str, str]] = []
    if system_prompt and system_prompt.strip():
        messages.append({"role": "system", "content": system_prompt.strip()})
    messages.append({"role": "user", "content": user_text.strip()})
    messages.append({"role": "assistant", "content": assistant_text.strip()})
    return {"messages": messages}


def append_records(
    dataset_path: str | Path,
    new_records: list[dict[str, Any]],
) -> tuple[int, int, list[str]]:
    """Validate and append non-duplicate records to a JSONL dataset file."""
    path = Path(dataset_path)
    path.parent.mkdir(parents=True, exist_ok=True)

    existing_fingerprints: set[str] = set()
    if path.exists() and path.stat().st_size > 0:
        existing, errors, _ = validate_dataset_file(path)
        if errors:
            return 0, 0, errors
        existing_fingerprints = {_conversation_fingerprint(rec) for rec in existing}

    accepted: list[dict[str, Any]] = []
    skipped_duplicates = 0
    rec_errors: list[str] = []

    for idx, rec in enumerate(new_records, start=1):
        rec_error, _ = validate_record(rec, idx)
        if rec_error:
            rec_errors.append(f"Line {idx}: {'; '.join(rec_error)}")
            continue

        fp = _conversation_fingerprint(rec)
        if fp in existing_fingerprints:
            skipped_duplicates += 1
            continue
        existing_fingerprints.add(fp)
        accepted.append(rec)

    if rec_errors:
        # Write accepted records despite some validation errors, then return errors
        with path.open("a", encoding="utf-8") as handle:
            for rec in accepted:
                handle.write(json.dumps(rec, ensure_ascii=False) + "\n")
        return len(accepted), skipped_duplicates, rec_errors

    with path.open("a", encoding="utf-8") as handle:
        for rec in accepted:
            handle.write(json.dumps(rec, ensure_ascii=False) + "\n")

    return len(accepted), skipped_duplicates, []


def load_csv_records(csv_path: str | Path, default_system_prompt: str) -> list[dict[str, Any]]:
    """Read Q&A pairs from a CSV file with 'user' and 'assistant' columns."""
    path = Path(csv_path)
    if not path.is_file():
        raise FileNotFoundError(f"CSV file not found: {path}")

    records: list[dict[str, Any]] = []
    with path.open("r", encoding="utf-8-sig", newline="") as handle:
        reader = csv.DictReader(handle)
        if not reader.fieldnames or not {"user", "assistant"}.issubset(set(reader.fieldnames)):
            raise ValueError("CSV must contain 'user' and 'assistant' header columns.")

        for row in reader:
            user_val = (row.get("user") or "").strip()
            assistant_val = (row.get("assistant") or "").strip()
            system_val = (row.get("system") or default_system_prompt).strip()
            records.append(make_record(user_val, assistant_val, system_val))

    return records


def collect_interactive_records(default_system_prompt: str) -> list[dict[str, Any]]:
    """Prompt the user in the terminal to enter Q&A pairs."""
    print("Interactive Dataset Builder (empty user prompt to finish)\n")
    collected: list[dict[str, Any]] = []
    while True:
        try:
            user_text = input("User question: ").strip()
        except EOFError:
            break
        if not user_text:
            break
        assistant_text = input("Assistant ideal answer: ").strip()
        if not assistant_text:
            print("[WARN] Empty assistant answer skipped.\n")
            continue
        collected.append(make_record(user_text, assistant_text, default_system_prompt))
        print(f"[QUEUED] Example #{len(collected)}\n")
    return collected


def main() -> int:
    parser = argparse.ArgumentParser(description="Add validated Q&A examples to the training dataset.")
    parser.add_argument("--config", default="configs/training_config.json", help="Path to config JSON.")
    parser.add_argument("--dataset", default=None, help="Override target JSONL path.")
    parser.add_argument("--add", action="store_true", help="Add one example via --user and --assistant.")
    parser.add_argument("--user", default=None, help="User prompt text for --add.")
    parser.add_argument("--assistant", default=None, help="Assistant reply text for --add.")
    parser.add_argument("--system", default=None, help="Optional system prompt override.")
    parser.add_argument("--from-csv", default=None, help="Import rows from CSV (user, assistant[, system]).")
    parser.add_argument("--interactive", action="store_true", help="Enter examples interactively.")
    args = parser.parse_args()

    config = load_config(args.config)
    dataset_path = args.dataset or config["dataset_path"]
    system_prompt = args.system if args.system is not None else config.get("system_prompt", "")

    new_records: list[dict[str, Any]] = []
    if args.add:
        if not args.user or not args.assistant:
            print("[ERROR] --add requires both --user and --assistant.", file=sys.stderr)
            return 1
        new_records.append(make_record(args.user, args.assistant, system_prompt))
    elif args.from_csv:
        new_records.extend(load_csv_records(args.from_csv, system_prompt))
    elif args.interactive:
        new_records.extend(collect_interactive_records(system_prompt))
    else:
        parser.print_help()
        return 1

    if not new_records:
        print("[INFO] No new examples to add.")
        return 0

    added, skipped, errors = append_records(dataset_path, new_records)
    if errors:
        for err in errors:
            print(f"[ERROR] {err}", file=sys.stderr)
        return 1

    print(f"[OK] Added {added} example(s) to {dataset_path} (skipped {skipped} duplicate(s)).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
