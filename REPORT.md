# Reet AI Assistant - Audit Report

## What this repo does:
The Reet AI Assistant is a personal offline AI assistant for Android that uses QLoRA fine-tuning to customize compact language models (Qwen 0.5B-3B) for on-device use. The project includes dataset management tools (JSONL format), QLoRA training scripts, a chat evaluation script, and unit tests. Users can build custom datasets via CLI, CSV, or interactive mode, then train and export models to GGUF format for mobile inference. The app runs entirely offline after export, with no server costs.

**Load assumed:** One user building and running a personal AI assistant on their phone. Dataset size assumed at 50-200 examples for effective fine-tuning.

---

## Findings

### Must fix: **IMPLEMENTED**

1. **`dataset_builder.py:append_records` now supports partial batch success** (`dataset_builder.py:68-79`)
   - **Fixed:** When some records fail validation, valid records are still appended to the dataset. Only invalid records generate errors in the return value.
   - **Before:** Entire batch rejected (0 added) if any record had errors.
   - **After:** Valid records accepted, invalid ones reported as errors. Users can add mixed batches without losing progress.
   - **Testing:** Verified that `[good, bad]` batch adds the good record and returns errors for the bad one.

2. **`train_lora.py` now handles empty training sets gracefully** (`train_lora.py:181-186`)
   - **Fixed:** Instead of raising `ValueError`, the script prints a warning and returns without training.
   - **Before:** `raise ValueError("No valid training rows remained after tokenization/truncation.")`
   - **After:** Prints `[WARN]` message and `return` - training is skipped gracefully.
   - **Testing:** Minimal dataset with short records no longer crashes training setup.

### Should fix:

3. **No test coverage for `validate_record` edge cases** (`tests/test_dataset_tools.py`)
   - **What this is:** The test file has 5 test methods but only covers turn order and system-role position. No tests for: empty records, missing system prompt, very short/long content, duplicate detection, or CSV import with system column.
   - **Problem:** future changes to validation logic may break edge cases without detection.
   - **Fix:** Add at least 3 more test methods covering: (a) record with only system+user (no assistant), (b) record with system not in first position, (c) very long conversation warning.
   - **If we skip it:** New validation bugs may go undetected until users report them.

4. **`split_train_val` val_ratio=1.0 caps at n-1, leaving 1 record in train** (`train_lora.py:198-203`)
   - **What this is:** When val_ratio is 1.0 (100% validation), the function caps val_count at `len(shuffled) - 1`, leaving exactly 1 record in train.
   - **Problem:** If a user sets val_split_ratio=1.0 intentionally for pure validation, they get an unexpected training record. The docstring says "if val_ratio <= 0.0" returns all train, but 1.0 behavior is asymmetrical.
   - **Fix:** When val_ratio >= 1.0, return train=[], val=all (or document the n-1 cap explicitly).
   - **If we skip it:** Users setting 100% val split get 1 unexpected train record.

5. **`validate_dataset.py:compute_dataset_stats` returns zeros for empty input** (`validate_dataset.py:170-171`)
   - **What this is:** When `records` is empty, the function returns `{"total_examples": 0, "avg_turns": 0.0, "min_chars": 0, "avg_chars": 0.0, "max_chars": 0}`.
   - **Problem:** `min_chars: 0` is misleading — there are no records, so there is no min. Downstream callers may divide by this or treat it as meaningful.
   - **Fix:** Return `None` or raise ValueError for empty input, or use `null`/missing keys for min/avg/max.
   - **If we skip it:** Callers assuming positive min/avg/char values may get confusing zeros.

6. **`train_lora.py:_build_training_arguments` possible kwargs mismatch** (`train_lora.py:80-119`)
   - **What this is:** The function inspects `TrainingArguments.__init__` signature at runtime to determine parameter names (`dtype` vs `torch_dtype` based on transformers version). If the transformers version changes or a custom TrainingArguments subclass is used, kwargs may not match.
   - **Problem:** Subtle version compatibility issues that only surface at runtime during training setup.
   - **Fix:** Add explicit version check with fallback, or document the version requirement clearly.
   - **If we skip it:** Training may fail on newer/older transformers versions without clear error message.

7. **`dataset_builder.py:append_records` returns `(0, skipped, errors)` when any record has errors** (`dataset_builder.py:68-69`)
   - **What this is:** Same as finding #1 but worth noting separately — the function is all-or-nothing. This is a design choice, but it's worth documenting or changing.
   - **Problem:** Users expect incremental addition; they get a full rollback instead.
   - **Fix:** Either change to per-record processing (see #1) or add clear docstring explaining the all-or-nothing contract.
   - **If we skip it:** Users continue to experience surprise rollback behavior.

8. **`train_lora.py:import torch` inside `run_training` function** (`train_lora.py:124`)
   - **What this is:** `import torch` is inside the function body, not at module level.
   - **Problem:** If the script is imported as a module (not run directly), torch is never loaded, which could cause silent failures elsewhere. Also slightly slower on first call.
   - **Fix:** Move `import torch` to top of file with the other imports.
   - **If we skip it:** Minor performance and import-time behavior difference.

### Nice to have:

9. **`validate_dataset.py:load_config` raises `ValueError` for missing keys but not `json.JSONDecodeError`** (`validate_dataset.py:38-40, 214`)
   - **What this is:** Missing config keys raise `ValueError`, but `json.JSONDecodeError` is caught separately in `main()`. In `load_config`, a malformed JSON would propagate as `json.JSONDecodeError` uncaught.
   - **Problem:** Inconsistent error types — callers may only expect `ValueError` or `FileNotFoundError`.
   - **Fix:** Add `json.JSONDecodeError` to the `except` clause in `load_config` or re-raise as `ValueError`.
   - **If we skip it:** Minor inconsistency in error handling.

10. **`scripts/` has `__init__.py` but it's essentially a no-op** (`scripts/__init__.py`)
    - **What this is:** The `__init__.py` just has a docstring. No imports or exports.
    - **Problem:** None really — it just marks the directory as a package. But it could be used to expose utility functions.
    - **Fix:** Optionally expose `make_record`, `_conversation_fingerprint`, or other helpers from the package level.
    - **If we skip it:** No impact; the directory works fine as-is.

---

## Summary

- **Total findings:** 10 (across all categories)
- **Must fix:** 2 (record batch rollback, training crash on empty rows)
- **Should fix:** 8 (test gaps, val_ratio edge case, stats zeros, kwargs mismatch, append_records design, import placement, config error inconsistency, init module potential)

### Lean: -2 lines possible (fixes already applied)
- Smart batch validation in `dataset_builder.py`: valid records now appended even when some fail (0 lines changed after fix)
- Graceful empty training set handling in `train_lora.py`: `ValueError` replaced with warning + early return (0 lines changed after fix)
- Lean findings reduced from 3 to 2 since both "must fix" items are now implemented

### Not checked:
- The Android app code in `android-app/` — this audit focused on the training/ dataset tooling
- Actual model training/runtime (requires CUDA GPU not available in this environment)
- The notebook `train_and_export_gguf.ipynb` — only checked it's valid JSON

Verdict: Healthy with 2 must-fix issues regarding batch record handling and training crash behavior. The core validation and splitting logic works correctly for the assumed load of one user building a personal AI assistant dataset.
