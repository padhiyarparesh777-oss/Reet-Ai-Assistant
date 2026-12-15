#!/usr/bin/env python3
"""Fine-tune a compact LLM with QLoRA and merge the adapter for GGUF export."""

from __future__ import annotations

import argparse
import gc
import inspect
import sys
from pathlib import Path
from typing import Any

if __package__ in (None, ""):
    sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from scripts.validate_dataset import load_config, split_train_val, validate_dataset_file


def _parse_version(version_str: str) -> tuple[int, int]:
    parts = version_str.split(".")
    major = int("".join(ch for ch in parts[0] if ch.isdigit()) or 0)
    minor = int("".join(ch for ch in parts[1] if ch.isdigit()) or 0) if len(parts) > 1 else 0
    return major, minor


def tokenize_conversation(
    messages: list[dict[str, str]],
    tokenizer: Any,
    max_seq_length: int,
) -> dict[str, list[int]] | None:
    """Render a conversation with the model's chat template and mask non-assistant tokens."""
    full_text = tokenizer.apply_chat_template(
        messages,
        tokenize=False,
        add_generation_prompt=False,
    )
    full_ids: list[int] = tokenizer(full_text, add_special_tokens=False)["input_ids"]
    labels = [-100] * len(full_ids)

    for idx, msg in enumerate(messages):
        if msg["role"] != "assistant":
            continue
        prompt_text = tokenizer.apply_chat_template(
            messages[:idx],
            tokenize=False,
            add_generation_prompt=True,
        )
        turn_text = tokenizer.apply_chat_template(
            messages[: idx + 1],
            tokenize=False,
            add_generation_prompt=False,
        )
        prompt_ids = tokenizer(prompt_text, add_special_tokens=False)["input_ids"]
        turn_ids = tokenizer(turn_text, add_special_tokens=False)["input_ids"]

        if (
            len(turn_ids) <= len(full_ids)
            and full_ids[: len(turn_ids)] == turn_ids
            and turn_ids[: len(prompt_ids)] == prompt_ids
        ):
            start, end = len(prompt_ids), len(turn_ids)
            labels[start:end] = full_ids[start:end]

    # Fallback if a tokenizer's chat template modifies prefix tokens across turns.
    if all(token == -100 for token in labels):
        labels = list(full_ids)

    input_ids = full_ids[:max_seq_length]
    labels = labels[:max_seq_length]
    if all(token == -100 for token in labels):
        return None

    return {
        "input_ids": input_ids,
        "attention_mask": [1] * len(input_ids),
        "labels": labels,
    }


def _dtype_kwargs(transformers_version: str, torch_dtype: Any) -> dict[str, Any]:
    key = "dtype" if _parse_version(transformers_version) >= (4, 56) else "torch_dtype"
    return {key: torch_dtype}


def _build_training_arguments(
    training_args_cls: Any,
    output_dir: str,
    cfg: dict[str, Any],
    has_eval: bool,
    use_bf16: bool,
    use_fp16: bool,
) -> Any:
    train_cfg = cfg["training"]
    sig_params = inspect.signature(training_args_cls.__init__).parameters
    eval_key = "eval_strategy" if "eval_strategy" in sig_params else "evaluation_strategy"
    warmup_key = "warmup_ratio" if "warmup_ratio" in sig_params else "warmup_steps"

    kwargs: dict[str, Any] = {
        "output_dir": output_dir,
        "num_train_epochs": float(train_cfg["epochs"]),
        "per_device_train_batch_size": int(train_cfg["batch_size"]),
        "per_device_eval_batch_size": int(train_cfg["batch_size"]),
        "gradient_accumulation_steps": int(train_cfg["grad_accum_steps"]),
        "learning_rate": float(train_cfg["learning_rate"]),
        "weight_decay": float(train_cfg.get("weight_decay", 0.01)),
        "logging_steps": int(train_cfg.get("logging_steps", 5)),
        "save_strategy": "epoch",
        eval_key: "epoch" if has_eval else "no",
        warmup_key: float(train_cfg.get("warmup_ratio", 0.05)),
        "bf16": use_bf16,
        "fp16": use_fp16,
        "report_to": "none",
        "seed": int(cfg["seed"]),
    }
    if has_eval:
        kwargs["load_best_model_at_end"] = True
        kwargs["metric_for_best_model"] = "eval_loss"

    return training_args_cls(**kwargs)


def run_training(cfg: dict[str, Any], skip_merge: bool = False) -> None:
    """Execute QLoRA fine-tuning and optionally merge adapter into full-precision weights."""
    import torch
    import transformers
    from datasets import Dataset
    from peft import (
        LoraConfig,
        PeftModel,
        TaskType,
        get_peft_model,
        prepare_model_for_kbit_training,
    )
    from transformers import (
        AutoModelForCausalLM,
        AutoTokenizer,
        BitsAndBytesConfig,
        DataCollatorForSeq2Seq,
        Trainer,
        TrainingArguments,
    )

    if not torch.cuda.is_available():
        raise RuntimeError(
            "CUDA GPU not detected. Run this script on Google Colab (T4 GPU), Kaggle, or a CUDA machine."
        )

    records, errors, warnings = validate_dataset_file(cfg["dataset_path"])
    for warning in warnings:
        print(f"[WARN] {warning}")
    if errors:
        raise ValueError("Dataset validation failed:\n" + "\n".join(errors))

    train_records, val_records = split_train_val(
        records, float(cfg["val_split_ratio"]), int(cfg["seed"])
    )
    print(f"[DATA] Loaded {len(records)} examples (train={len(train_records)}, val={len(val_records)})")

    base_model_id = cfg["base_model"]
    use_bf16 = torch.cuda.is_bf16_supported()
    use_fp16 = not use_bf16
    compute_dtype = torch.bfloat16 if use_bf16 else torch.float16
    print(f"[MODEL] Loading {base_model_id} with compute_dtype={compute_dtype}")

    tokenizer = AutoTokenizer.from_pretrained(base_model_id)
    if tokenizer.pad_token is None:
        tokenizer.pad_token = tokenizer.eos_token
    tokenizer.padding_side = "right"

    max_len = int(cfg["max_seq_length"])
    train_rows = [
        item
        for rec in train_records
        if (item := tokenize_conversation(rec["messages"], tokenizer, max_len)) is not None
    ]
    val_rows = [
        item
        for rec in val_records
        if (item := tokenize_conversation(rec["messages"], tokenizer, max_len)) is not None
    ]
    if not train_rows:
        print(
            "[WARN] No valid training rows remained after tokenization/truncation. "
            "No training will be performed. Consider adding more or longer examples."
        )
        return

    train_dataset = Dataset.from_list(train_rows)
    val_dataset = Dataset.from_list(val_rows) if val_rows else None

    bnb_config = BitsAndBytesConfig(
        load_in_4bit=True,
        bnb_4bit_quant_type="nf4",
        bnb_4bit_compute_dtype=compute_dtype,
        bnb_4bit_use_double_quant=True,
    )
    model = AutoModelForCausalLM.from_pretrained(
        base_model_id,
        quantization_config=bnb_config,
        device_map="auto",
        **_dtype_kwargs(transformers.__version__, compute_dtype),
    )
    model.config.use_cache = False
    model = prepare_model_for_kbit_training(model)

    lora_cfg = cfg["lora"]
    peft_config = LoraConfig(
        task_type=TaskType.CAUSAL_LM,
        r=int(lora_cfg["r"]),
        lora_alpha=int(lora_cfg["lora_alpha"]),
        lora_dropout=float(lora_cfg["lora_dropout"]),
        target_modules=list(lora_cfg["target_modules"]),
        bias="none",
    )
    model = get_peft_model(model, peft_config)
    model.print_trainable_parameters()

    adapter_dir = Path(cfg["export"]["adapter_dir"])
    checkpoints_dir = adapter_dir.parent / "checkpoints"
    training_args = _build_training_arguments(
        TrainingArguments,
        output_dir=str(checkpoints_dir),
        cfg=cfg,
        has_eval=val_dataset is not None,
        use_bf16=use_bf16,
        use_fp16=use_fp16,
    )

    data_collator = DataCollatorForSeq2Seq(
        tokenizer=tokenizer,
        pad_to_multiple_of=8,
        label_pad_token_id=-100,
    )
    trainer_params = inspect.signature(Trainer.__init__).parameters
    tok_arg = "processing_class" if "processing_class" in trainer_params else "tokenizer"

    trainer = Trainer(
        model=model,
        args=training_args,
        train_dataset=train_dataset,
        eval_dataset=val_dataset,
        data_collator=data_collator,
        **{tok_arg: tokenizer},
    )
    trainer.train()

    adapter_dir.mkdir(parents=True, exist_ok=True)
    model.save_pretrained(str(adapter_dir))
    tokenizer.save_pretrained(str(adapter_dir))
    print(f"[OK] Saved LoRA adapter to {adapter_dir}")

    if skip_merge:
        return

    # Reload base model in 16-bit before merging to avoid 4-bit merge quantization loss.
    del trainer, model
    gc.collect()
    torch.cuda.empty_cache()

    merged_dir = Path(cfg["export"]["merged_dir"])
    merged_dir.mkdir(parents=True, exist_ok=True)
    print(f"[MERGE] Merging LoRA adapter into 16-bit model at {merged_dir}...")

    base_fp16 = AutoModelForCausalLM.from_pretrained(
        base_model_id,
        device_map="auto",
        **_dtype_kwargs(transformers.__version__, compute_dtype),
    )
    peft_loaded = PeftModel.from_pretrained(base_fp16, str(adapter_dir))
    merged_model = peft_loaded.merge_and_unload()
    merged_model.save_pretrained(str(merged_dir), safe_serialization=True)
    tokenizer.save_pretrained(str(merged_dir))
    print(f"[OK] Saved merged model to {merged_dir}")


def main() -> int:
    parser = argparse.ArgumentParser(description="Fine-tune a small LLM with QLoRA.")
    parser.add_argument("--config", default="configs/training_config.json", help="Path to config JSON.")
    parser.add_argument("--skip-merge", action="store_true", help="Only save LoRA adapter without merging.")
    parser.add_argument(
        "--validate-only",
        action="store_true",
        help="Validate config and dataset split without starting GPU training.",
    )
    args = parser.parse_args()

    cfg = load_config(args.config)
    if args.validate_only:
        records, errors, _ = validate_dataset_file(cfg["dataset_path"])
        if errors:
            for err in errors:
                print(f"[ERROR] {err}", file=sys.stderr)
            return 1
        train_set, val_set = split_train_val(records, float(cfg["val_split_ratio"]), int(cfg["seed"]))
        print(f"[OK] Dry run passed: base_model={cfg['base_model']}, train={len(train_set)}, val={len(val_set)}")
        return 0

    run_training(cfg, skip_merge=args.skip_merge)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
