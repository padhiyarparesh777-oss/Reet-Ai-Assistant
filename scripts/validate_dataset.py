#!/usr/bin/env python3
"""Validate training configuration and JSONL chat datasets without external dependencies."""

from __future__ import annotations

import argparse
import json
import random
import sys
from pathlib import Path
from typing import Any

VALID_ROLES = {"system", "user", "assistant"}
REQUIRED_CONFIG_KEYS = {
    "base_model",
    "dataset_path",
    "val_split_ratio",
    "seed",
    "max_seq_length",
    "lora",
    "training",
    "export",
}


def load_config(config_path: str | Path) -> dict[str, Any]:
    """Load and validate the central JSON training configuration."""
    path = Path(config_path)
    if not path.is_file():
        raise FileNotFoundError(f"Config file not found: {path}")

    with path.open("r", encoding="utf-8") as handle:
        config = json.load(handle)

    if not isinstance(config, dict):
        raise ValueError("Config root must be a JSON object.")

    missing = REQUIRED_CONFIG_KEYS - set(config.keys())
    if missing:
        raise ValueError(f"Missing required config keys: {sorted(missing)}")

    val_ratio = config["val_split_ratio"]
    if not isinstance(val_ratio, (int, float)) or not (0.0 <= float(val_ratio) < 1.0):
        raise ValueError("val_split_ratio must be in [0.0, 1.0).")

    if int(config["max_seq_length"]) < 64:
        raise ValueError("max_seq_length must be at least 64.")

    return config


def load_jsonl(path: str | Path) -> tuple[list[tuple[int, Any]], list[str]]:
    """Read a JSONL file into (line_number, parsed_object) pairs and syntax errors."""
    file_path = Path(path)
    if not file_path.is_file():
        raise FileNotFoundError(f"Dataset file not found: {file_path}")

    parsed: list[tuple[int, Any]] = []
    errors: list[str] = []

    with file_path.open("r", encoding="utf-8") as handle:
        for line_no, raw_line in enumerate(handle, start=1):
            stripped = raw_line.strip()
            if not stripped:
                continue
            try:
                parsed.append((line_no, json.loads(stripped)))
            except json.JSONDecodeError as exc:
                errors.append(f"Line {line_no}: Invalid JSON ({exc.msg}).")

    return parsed, errors


def validate_record(record: Any, line_no: int) -> tuple[list[str], list[str]]:
    """Validate one conversation record in OpenAI/HuggingFace messages schema."""
    errors: list[str] = []
    warnings: list[str] = []

    if not isinstance(record, dict):
        return [f"Line {line_no}: Record must be a JSON object."], warnings

    messages = record.get("messages")
    if not isinstance(messages, list) or not messages:
        return [f"Line {line_no}: 'messages' must be a non-empty list."], warnings

    expected_turn = "user"
    has_user = False
    has_assistant = False

    for idx, msg in enumerate(messages):
        if not isinstance(msg, dict):
            errors.append(f"Line {line_no}, message {idx}: Must be an object.")
            continue

        role = msg.get("role")
        content = msg.get("content")
        if role not in VALID_ROLES:
            errors.append(f"Line {line_no}, message {idx}: Invalid role {role!r}.")
            continue

        if not isinstance(content, str) or not content.strip():
            errors.append(f"Line {line_no}, message {idx}: 'content' must be a non-empty string.")
            continue

        if role == "system":
            if idx != 0:
                errors.append(f"Line {line_no}, message {idx}: 'system' role must only appear first.")
            continue

        if role != expected_turn:
            errors.append(
                f"Line {line_no}, message {idx}: Expected role '{expected_turn}', got '{role}'."
            )
        if role == "user":
            has_user = True
            expected_turn = "assistant"
        elif role == "assistant":
            has_assistant = True
            expected_turn = "user"
            if len(content.strip()) < 5:
                warnings.append(f"Line {line_no}, message {idx}: Very short assistant reply (<5 chars).")

    if not has_user or not has_assistant:
        errors.append(f"Line {line_no}: Must contain at least one 'user' and one 'assistant' turn.")
    elif messages[-1].get("role") != "assistant":
        errors.append(f"Line {line_no}: Conversation must end with an 'assistant' message.")

    total_chars = sum(len(m.get("content", "")) for m in messages if isinstance(m, dict))
    if total_chars > 6000:
        warnings.append(
            f"Line {line_no}: Conversation is {total_chars} chars and may truncate at max_seq_length=512."
        )

    return errors, warnings


def validate_dataset_file(path: str | Path) -> tuple[list[dict[str, Any]], list[str], list[str]]:
    """Load and validate an entire JSONL dataset file."""
    parsed_rows, errors = load_jsonl(path)
    warnings: list[str] = []
    valid_records: list[dict[str, Any]] = []
    seen_conversations: set[str] = set()

    if not parsed_rows and not errors:
        errors.append("Dataset file contains no examples.")
        return valid_records, errors, warnings

    for line_no, obj in parsed_rows:
        rec_errors, rec_warnings = validate_record(obj, line_no)
        errors.extend(rec_errors)
        warnings.extend(rec_warnings)
        if rec_errors:
            continue

        fingerprint = json.dumps(
            [(m["role"], m["content"].strip()) for m in obj["messages"] if m["role"] != "system"],
            ensure_ascii=False,
        )
        if fingerprint in seen_conversations:
            warnings.append(f"Line {line_no}: Duplicate conversation detected.")
        else:
            seen_conversations.add(fingerprint)
        valid_records.append(obj)

    return valid_records, errors, warnings


def compute_dataset_stats(records: list[dict[str, Any]]) -> dict[str, Any]:
    """Compute summary statistics for validated conversation records."""
    if not records:
        return {"total_examples": 0, "avg_turns": 0.0, "min_chars": 0, "avg_chars": 0.0, "max_chars": 0}

    char_lengths = [
        sum(len(msg["content"]) for msg in rec["messages"])
        for rec in records
    ]
    turn_counts = [
        sum(1 for msg in rec["messages"] if msg["role"] in {"user", "assistant"})
        for rec in records
    ]

    return {
        "total_examples": len(records),
        "avg_turns": round(sum(turn_counts) / len(turn_counts), 2),
        "min_chars": min(char_lengths),
        "avg_chars": round(sum(char_lengths) / len(char_lengths), 1),
        "max_chars": max(char_lengths),
    }


def split_train_val(
    records: list[dict[str, Any]], val_ratio: float, seed: int
) -> tuple[list[dict[str, Any]], list[dict[str, Any]]]:
    """Deterministically split records into training and validation subsets."""
    shuffled = list(records)
    random.Random(seed).shuffle(shuffled)

    if len(shuffled) < 2 or val_ratio <= 0.0:
        return shuffled, []

    val_count = max(1, round(len(shuffled) * val_ratio))
    val_count = min(val_count, len(shuffled) - 1)
    return shuffled[val_count:], shuffled[:val_count]


def main() -> int:
    parser = argparse.ArgumentParser(description="Validate training config and JSONL dataset.")
    parser.add_argument("--config", default="configs/training_config.json", help="Path to config JSON.")
    parser.add_argument("--dataset", default=None, help="Optional override path to dataset JSONL.")
    args = parser.parse_args()

    try:
        config = load_config(args.config)
    except (FileNotFoundError, ValueError, json.JSONDecodeError) as exc:
        print(f"[ERROR] Config validation failed: {exc}", file=sys.stderr)
        return 1

    dataset_path = Path(args.dataset or config["dataset_path"])
    try:
        records, errors, warnings = validate_dataset_file(dataset_path)
    except FileNotFoundError as exc:
        print(f"[ERROR] {exc}", file=sys.stderr)
        return 1

    for warning in warnings:
        print(f"[WARN] {warning}")

    if errors:
        for error in errors:
            print(f"[ERROR] {error}", file=sys.stderr)
        return 1

    stats = compute_dataset_stats(records)
    train_set, val_set = split_train_val(records, float(config["val_split_ratio"]), int(config["seed"]))

    print(f"[OK] Config valid: base_model={config['base_model']}")
    print(
        "[OK] Dataset valid: "
        f"{stats['total_examples']} examples "
        f"(train={len(train_set)}, val={len(val_set)}), "
        f"avg_turns={stats['avg_turns']}, "
        f"chars min/avg/max={stats['min_chars']}/{stats['avg_chars']}/{stats['max_chars']}"
    )
    if stats["total_examples"] < 50:
        print(
            "[TIP] Starter dataset has <50 examples. Adding 50–200 custom examples "
            "gives noticeably better fine-tuning results."
        )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
