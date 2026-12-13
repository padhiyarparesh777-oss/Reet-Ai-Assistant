#!/usr/bin/env python3
"""Compare the base model against the fine-tuned model or chat interactively."""

from __future__ import annotations

import argparse
import sys
from pathlib import Path
from typing import Any

if __package__ in (None, ""):
    sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from scripts.train_lora import _dtype_kwargs
from scripts.validate_dataset import load_config

DEFAULT_TEST_PROMPTS = [
    "Hey Reet, tum kaun ho aur kya kar sakte ho?",
    "Kya tumhe chalane ke liye internet chahiye?",
    "Aaj ka live petrol price kya hai Delhi mein?",
    "Phone mein fast chalne ke liye AI model ko chhota kaise banate hain?",
]


def generate_reply(
    model: Any,
    tokenizer: Any,
    system_prompt: str,
    user_prompt: str,
    max_new_tokens: int = 160,
) -> str:
    """Generate a single assistant reply using the model's chat template."""
    import torch

    messages = [
        {"role": "system", "content": system_prompt},
        {"role": "user", "content": user_prompt},
    ]
    prompt_text = tokenizer.apply_chat_template(
        messages,
        tokenize=False,
        add_generation_prompt=True,
    )
    inputs = tokenizer(prompt_text, return_tensors="pt").to(model.device)
    prompt_len = inputs["input_ids"].shape[-1]

    with torch.no_grad():
        output_ids = model.generate(
            **inputs,
            max_new_tokens=max_new_tokens,
            do_sample=True,
            temperature=0.6,
            top_p=0.9,
            pad_token_id=tokenizer.eos_token_id,
        )

    generated_ids = output_ids[0][prompt_len:]
    return tokenizer.decode(generated_ids, skip_special_tokens=True).strip()


def load_model_and_tokenizer(model_path: str) -> tuple[Any, Any]:
    """Load a causal LM and tokenizer cleanly across Transformers v4/v5."""
    import torch
    import transformers
    from transformers import AutoModelForCausalLM, AutoTokenizer

    dtype = torch.float16 if torch.cuda.is_available() else torch.float32
    tokenizer = AutoTokenizer.from_pretrained(model_path)
    if tokenizer.pad_token is None:
        tokenizer.pad_token = tokenizer.eos_token

    model = AutoModelForCausalLM.from_pretrained(
        model_path,
        device_map="auto" if torch.cuda.is_available() else None,
        **_dtype_kwargs(transformers.__version__, dtype),
    )
    model.eval()
    return model, tokenizer


def run_comparison(cfg: dict[str, Any], prompts: list[str], max_new_tokens: int) -> None:
    """Print side-by-side outputs for the base model and fine-tuned merged model."""
    merged_dir = Path(cfg["export"]["merged_dir"])
    if not merged_dir.exists():
        raise FileNotFoundError(
            f"Merged model directory not found: {merged_dir}. Run train_lora.py first."
        )

    system_prompt = cfg.get("system_prompt", "")
    print(f"[1/2] Evaluating base model: {cfg['base_model']}")
    base_model, base_tok = load_model_and_tokenizer(cfg["base_model"])
    base_replies = [
        generate_reply(base_model, base_tok, system_prompt, prompt, max_new_tokens)
        for prompt in prompts
    ]
    del base_model

    print(f"[2/2] Evaluating fine-tuned model: {merged_dir}")
    ft_model, ft_tok = load_model_and_tokenizer(str(merged_dir))
    ft_replies = [
        generate_reply(ft_model, ft_tok, system_prompt, prompt, max_new_tokens)
        for prompt in prompts
    ]

    for idx, prompt in enumerate(prompts, start=1):
        print("\n" + "=" * 72)
        print(f"Prompt {idx}: {prompt}")
        print("-" * 72)
        print(f"[Base Model]:\n{base_replies[idx - 1]}\n")
        print(f"[Fine-Tuned]:\n{ft_replies[idx - 1]}")
    print("=" * 72)


def run_interactive(model_path: str, system_prompt: str, max_new_tokens: int) -> None:
    """Start an interactive terminal chat session with a loaded model."""
    model, tokenizer = load_model_and_tokenizer(model_path)
    print(f"Loaded {model_path}. Type 'exit' to quit.\n")
    while True:
        try:
            user_input = input("You: ").strip()
        except EOFError:
            break
        if not user_input or user_input.lower() in {"exit", "quit"}:
            break
        reply = generate_reply(model, tokenizer, system_prompt, user_input, max_new_tokens)
        print(f"Reet: {reply}\n")


def main() -> int:
    parser = argparse.ArgumentParser(description="Evaluate or chat with your fine-tuned model.")
    parser.add_argument("--config", default="configs/training_config.json", help="Path to config JSON.")
    parser.add_argument("--interactive", action="store_true", help="Chat interactively with merged model.")
    parser.add_argument("--model-path", default=None, help="Optional model path for interactive mode.")
    parser.add_argument("--max-new-tokens", type=int, default=160, help="Max tokens per reply.")
    args = parser.parse_args()

    cfg = load_config(args.config)
    if args.interactive:
        target_model = args.model_path or cfg["export"]["merged_dir"]
        run_interactive(target_model, cfg.get("system_prompt", ""), args.max_new_tokens)
        return 0

    run_comparison(cfg, DEFAULT_TEST_PROMPTS, args.max_new_tokens)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
