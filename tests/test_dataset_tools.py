"""Unit tests for config, dataset validation, splitting, and dataset builder tools."""

from __future__ import annotations

import csv
import json
import tempfile
import unittest
from pathlib import Path

from scripts.dataset_builder import append_records, load_csv_records, make_record
from scripts.validate_dataset import (
    compute_dataset_stats,
    load_config,
    split_train_val,
    validate_dataset_file,
    validate_record,
)

REPO_ROOT = Path(__file__).resolve().parent.parent


class TestProjectAssets(unittest.TestCase):
    def test_repo_config_and_starter_dataset_are_valid(self) -> None:
        cfg = load_config(REPO_ROOT / "configs" / "training_config.json")
        records, errors, warnings = validate_dataset_file(REPO_ROOT / cfg["dataset_path"])
        self.assertEqual(errors, [])
        self.assertEqual(warnings, [])
        self.assertGreaterEqual(len(records), 20)

        stats = compute_dataset_stats(records)
        self.assertEqual(stats["total_examples"], len(records))
        self.assertGreater(stats["avg_chars"], 0)

    def test_notebook_is_valid_nbformat_json(self) -> None:
        nb_path = REPO_ROOT / "notebooks" / "train_and_export_gguf.ipynb"
        nb = json.loads(nb_path.read_text(encoding="utf-8"))
        self.assertEqual(nb.get("nbformat"), 4)
        self.assertIsInstance(nb.get("cells"), list)
        self.assertGreaterEqual(len(nb["cells"]), 8)


class TestDatasetValidation(unittest.TestCase):
    def test_rejects_bad_turn_order_and_missing_assistant_end(self) -> None:
        bad_turn = {
            "messages": [
                {"role": "user", "content": "Hello"},
                {"role": "user", "content": "Still waiting"},
            ]
        }
        errors, _ = validate_record(bad_turn, 1)
        self.assertTrue(errors)

    def test_rejects_system_role_after_first_position(self) -> None:
        bad_sys = {
            "messages": [
                {"role": "user", "content": "Hi"},
                {"role": "system", "content": "Late system"},
                {"role": "assistant", "content": "Hello!"},
            ]
        }
        errors, _ = validate_record(bad_sys, 1)
        self.assertTrue(any("only appear first" in err for err in errors))

    def test_split_train_val_is_deterministic_and_non_empty(self) -> None:
        records = [make_record(f"Question {i}", f"Answer {i}") for i in range(10)]
        train_a, val_a = split_train_val(records, 0.2, seed=42)
        train_b, val_b = split_train_val(records, 0.2, seed=42)

        self.assertEqual(train_a, train_b)
        self.assertEqual(val_a, val_b)
        self.assertEqual(len(train_a) + len(val_a), 10)
        self.assertEqual(len(val_a), 2)


class TestDatasetBuilder(unittest.TestCase):
    def test_append_records_skips_duplicates_and_validates(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            ds_path = Path(tmp) / "train.jsonl"
            first = [make_record("What is my name?", "Your name is Paresh.", "System")]
            added, skipped, errors = append_records(ds_path, first)
            self.assertEqual((added, skipped, errors), (1, 0, []))

            duplicate_plus_new = [
                make_record("What is my name?", "Your name is Paresh.", "Different system"),
                make_record("Where do I live?", "You live in India.", "System"),
            ]
            added2, skipped2, errors2 = append_records(ds_path, duplicate_plus_new)
            self.assertEqual((added2, skipped2, errors2), (1, 1, []))

            loaded, load_errors, _ = validate_dataset_file(ds_path)
            self.assertEqual(load_errors, [])
            self.assertEqual(len(loaded), 2)

    def test_csv_import(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            csv_path = Path(tmp) / "qa.csv"
            with csv_path.open("w", encoding="utf-8", newline="") as handle:
                writer = csv.DictWriter(handle, fieldnames=["user", "assistant"])
                writer.writeheader()
                writer.writerow({"user": "Hi AI", "assistant": "Hello there!"})
                writer.writerow({"user": "2+2?", "assistant": "2+2 equals 4."})

            records = load_csv_records(csv_path, "Default sys")
            self.assertEqual(len(records), 2)
            self.assertEqual(records[0]["messages"][0]["role"], "system")
            self.assertEqual(records[1]["messages"][2]["content"], "2+2 equals 4.")


if __name__ == "__main__":
    unittest.main()
