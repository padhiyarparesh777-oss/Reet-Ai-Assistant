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


def get_model_info(model_key: str) -> dict:
    """Get model configuration details from the training config."""
    config_path = Path(__file__).resolve().parent.parent / "configs" / "training_config.json"
    import json
    with open(config_path, "r", encoding="utf-8") as f:
        config = json.load(f)
    options = config.get("model_selection", {}).get("options", {})
    selected = config.get("model_selection", {}).get("selected", "qwen_0.5b")
    return options.get(model_key, options.get(selected, {})), selected

def list_models() -> None:
    """List all available model options with details."""
    # get_model_info is defined in this same file, no need to import
    _, selected = get_model_info("qwen_0.5b")
    print("Available AI Models for Reet AI Assistant:")
    print("=" * 60)
    config_path = Path(__file__).resolve().parent.parent / "configs" / "training_config.json"
    import json
    with open(config_path, "r", encoding="utf-8") as f:
        config = json.load(f)
    options = config.get("model_selection", {}).get("options", {})
    for key, info in options.items():
        marker = " ← SELECTED" if key == selected else ""
        print(f"\n{key}{marker}:")
        print(f"  Name: {info.get('name', 'N/A')}")
        print(f"  GGUF file: {info.get('gguf', 'N/A')}")
        print(f"  Size: {info.get('size_mb', 'N/A')} MB")
        print(f"  Speed: ~{info.get('speed_tokens_sec', 'N/A')} tokens/sec")
        print(f"  Languages: {', '.join(info.get('languages', []))}")
        print(f"  Best for: {info.get('best_for', 'N/A')}")

def download_model(model_key: str) -> None:
    """Print download instructions for a model."""
    _, selected = get_model_info(model_key)
    options = {
        "qwen_0.5b": {
            "hf_repo": "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
            "gguf_file": "qwen-2.5-0.5b-instruct-Q4_K_M.gguf",
            "size_mb": 400,
            "speed": "20-40 tokens/sec on phone CPU"
        },
        "phi_3_mini": {
            "hf_repo": "microsoft/Phi-3-mini-4k-instruct-GGUF",
            "gguf_file": "phi-3-mini-4k-instruct-Q4_K_M.gguf",
            "size_mb": 2048,
            "speed": "25-35 tokens/sec on phone CPU"
        },
        "mistral_7b": {
            "hf_repo": "mistralai/Mistral-7B-Instruct-v0.1-GGUF",
            "gguf_file": "mistral-7b-instruct-Q4_K_M.gguf",
            "size_mb": 4500,
            "speed": "15-25 tokens/sec on phone CPU"
        }
    }
    info = options.get(model_key, options.get(selected, {}))
    if not info:
        print(f"Model '{model_key}' not found in configuration.")
        return
    print(f"Model: {model_key}")
    print(f"Hugging Face: {info['hf_repo']}")
    print(f"GGUF filename: {info['gguf_file']}")
    print(f"Estimated size: {info['size_mb']} MB")
    print(f"Expected speed: {info['speed']}")
    print("\nDownload command (once gguf is installed):")
    print("  python3 -c \"")
    print("from llama_cpp import Llama")
    print("llm = Llama(")
    print("    model_path='", end="")
    print(info['gguf_file'], end="")
    print("', n_gpu_layers=0, n_ctx=512, verbose=False)")
    print("output = llm('Hey Reet, test karo!', max_tokens=20, echo=False)")
    print("print(output['choices'][0]['text'])")
    print(")\"")

def select_model(model_key: str) -> None:
    """Select a model in the training config."""
    config_path = Path(__file__).resolve().parent.parent / "configs" / "training_config.json"
    import json
    with open(config_path, "r", encoding="utf-8") as f:
        config = json.load(f)
    options = config.get("model_selection", {}).get("options", {})
    if model_key not in options:
        print(f"Available models: {', '.join(options.keys())}")
        print(f"Error: '{model_key}' is not a valid model option.")
        return
    config["model_selection"]["selected"] = model_key
    with open(config_path, "w", encoding="utf-8") as f:
        json.dump(config, f, indent=2)
    print(f"✅ Selected model: {model_key}")
    print("Config updated: configs/training_config.json")

def main() -> int:
    parser = argparse.ArgumentParser(description="Add validated Q&A examples to the training dataset and manage AI models.")
    parser.add_argument("--config", default="configs/training_config.json", help="Path to config JSON.")
    parser.add_argument("--dataset", default=None, help="Override target JSONL path.")
    parser.add_argument("--add", action="store_true", help="Add one example via --user and --assistant.")
    parser.add_argument("--user", default=None, help="User prompt text for --add.")
    parser.add_argument("--assistant", default=None, help="Assistant reply text for --add.")
    parser.add_argument("--system", default=None, help="Optional system prompt override.")
    parser.add_argument("--from-csv", default=None, help="Import rows from CSV (user, assistant[, system]).")
    parser.add_argument("--interactive", action="store_true", help="Enter examples interactively.")
    parser.add_argument("--list-models", action="store_true", help="List all available AI models with specs.")
    parser.add_argument("--download-model", type=str, help="Print download instructions for a model (use --list-models first to see keys).")
    parser.add_argument("--select-model", type=str, help="Select AI model for inference (keys: qwen_0.5b, phi_3_mini, mistral_7b).")
    args = parser.parse_args()

    config = load_config(args.config)
    dataset_path = args.dataset or config["dataset_path"]
    system_prompt = args.system if args.system is not None else config.get("system_prompt", "")

    # Handle model selection
    if args.select_model:
        select_model(args.select_model)
        return 0

    # Handle model listing
    if args.list_models:
        # Import here to avoid circular issues at module load
        from scripts.dataset_builder import get_model_info
        _, selected = get_model_info("qwen_0.5b")
        print("Available AI Models for Reet AI Assistant:")
        print("=" * 60)
        config_path = Path(__file__).resolve().parent.parent / "configs" / "training_config.json"
        import json
        with open(config_path, "r", encoding="utf-8") as f:
            config = json.load(f)
        options = config.get("model_selection", {}).get("options", {})
        for key, info in options.items():
            marker = " ← SELECTED" if key == selected else ""
            print(f"\n{key}{marker}:")
            print(f"  Name: {info.get('name', 'N/A')}")
            print(f"  GGUF file: {info.get('gguf', 'N/A')}")
            print(f"  Size: {info.get('size_mb', 'N/A')} MB")
            print(f"  Speed: ~{info.get('speed_tokens_sec', 'N/A')} tokens/sec")
            print(f"  Languages: {', '.join(info.get('languages', []))}")
            print(f"  Best for: {info.get('best_for', 'N/A')}")
        return 0

    # Handle download instructions
    if args.download_model:
        # Import here to avoid circular issues at module load
        from scripts.dataset_builder import get_model_info, download_model as download_model_func
        _, selected = get_model_info("qwen_0.5b")
        options = {
            "qwen_0.5b": {
                "hf_repo": "Qwen/Qwen2.5-0.5B-Instruct-GGUF",
                "gguf_file": "qwen-2.5-0.5b-instruct-Q4_K_M.gguf",
                "size_mb": 400,
                "speed": "20-40 tokens/sec on phone CPU"
            },
            "phi_3_mini": {
                "hf_repo": "microsoft/Phi-3-mini-4k-instruct-GGUF",
                "gguf_file": "phi-3-mini-4k-instruct-Q4_K_M.gguf",
                "size_mb": 2048,
                "speed": "25-35 tokens/sec on phone CPU"
            },
            "mistral_7b": {
                "hf_repo": "mistralai/Mistral-7B-Instruct-v0.1-GGUF",
                "gguf_file": "mistral-7b-instruct-Q4_K_M.gguf",
                "size_mb": 4500,
                "speed": "15-25 tokens/sec on phone CPU"
            }
        }
        info = options.get(args.download_model, options.get(selected, {}))
        if not info:
            print(f"Model '{args.download_model}' not found in configuration.")
            print(f"Available: {', '.join(options.keys())}")
            return
        print(f"Model: {args.download_model}")
        print(f"Hugging Face: {info['hf_repo']}")
        print(f"GGUF filename: {info['gguf_file']}")
        print(f"Estimated size: {info['size_mb']} MB")
        print(f"Expected speed: {info['speed']}")
        print("\nDownload command (once gguf is installed):")
        print("  python3 -c \"")
        print("from llama_cpp import Llama")
        print("llm = Llama(")
        print("    model_path='", end="")
        print(info['gguf_file'], end="")
        print("', n_gpu_layers=0, n_ctx=512, verbose=False)")
        print("output = llm('Hey Reet, test karo!', max_tokens=20, echo=False)")
        print("print(output['choices'][0]['text'])")
        print(")\"")
        return 0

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
