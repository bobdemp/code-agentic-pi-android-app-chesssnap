"""The training recipe: the corpus's augmentation as RF-DETR reads it, and what a run records.

The seven augmentations are the corpus's own, read from its config so the data and the recipe cannot
disagree; the train kwargs are the fine-tune's whole; and a run record is refused unless VRAM,
training time, mAP and the fixture report's own columns are all in it.
"""
from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

import support
from detector.config import AMP_DTYPES, load_recipe
from detector.errors import RecipeError
from detector.recipe import (
    corpus_augmentation,
    corpus_classes,
    model_kwargs,
    run_record,
    train_kwargs,
    validate_export_record,
)

AUGMENTATION_NAMES = ["light", "contrast", "shadow", "blur", "jpeg", "perspective", "scale"]


def leaf_transforms(config: dict) -> list[tuple[str, dict]]:
    """The transforms a RF-DETR `aug_config` dict applies, containers flattened in order."""
    leaves: list[tuple[str, dict]] = []
    for name, params in config.items():
        if name in ("Sequential", "OneOf", "SomeOf"):
            for nested in params["transforms"]:
                leaves.extend(leaf_transforms(nested))
        else:
            leaves.append((name, params))
    return leaves


class TheAugmentationIsTheCorpusConfig(unittest.TestCase):
    def test_all_seven_augmentations_are_read_from_the_corpus_config(self) -> None:
        config = corpus_augmentation(support.CORPUS_CONFIG)

        self.assertIsInstance(config, dict)
        transforms = [name for name, _ in leaf_transforms(config)]
        self.assertEqual(
            [
                "RandomBrightnessContrast", "RandomBrightnessContrast", "RandomShadow",
                "GaussianBlur", "ImageCompression", "Perspective", "RandomScale",
            ],
            transforms,
        )
        corpus = support.json.loads(support.CORPUS_CONFIG.read_text())["augmentation"]
        for name, (transform, params) in zip(AUGMENTATION_NAMES, leaf_transforms(config)):
            self.assertEqual(corpus[name]["transform"], transform)
            self.assertEqual(corpus[name]["params"], params)
            self.assertIn("p", params)

    def test_the_aug_config_is_a_dict_of_parameter_dicts(self) -> None:
        config = corpus_augmentation(support.CORPUS_CONFIG)

        # RF-DETR's TrainConfig declares `aug_config: Optional[Dict[str, Any]]` and its
        # Albumentations pipeline reads each value as a parameter dict (#67).
        for name, params in config.items():
            self.assertIsInstance(name, str)
            self.assertIsInstance(params, dict)

    def test_light_and_contrast_survive_as_two_transforms(self) -> None:
        config = corpus_augmentation(support.CORPUS_CONFIG)

        # A dict keyed by transform name cannot hold `RandomBrightnessContrast` twice, so both
        # entries sit in a `Sequential` at p 1.0 and keep their own probabilities.
        self.assertIn("Sequential", config)
        sequential = config["Sequential"]
        self.assertEqual(1.0, sequential["p"])
        brightness = [entry for entry in sequential["transforms"]
                      if "RandomBrightnessContrast" in entry]
        self.assertEqual(2, len(brightness))
        self.assertNotEqual(brightness[0]["RandomBrightnessContrast"],
                            brightness[1]["RandomBrightnessContrast"])
        self.assertEqual(0.5, brightness[0]["RandomBrightnessContrast"]["p"])
        self.assertEqual(0.5, brightness[1]["RandomBrightnessContrast"]["p"])
        self.assertEqual(6, len(config))

    def test_a_missing_augmentation_is_refused(self) -> None:
        corpus = support.json.loads(support.CORPUS_CONFIG.read_text())
        del corpus["augmentation"]["shadow"]
        with tempfile.TemporaryDirectory() as directory:
            path = support.write_json(Path(directory) / "config.json", corpus)
            with self.assertRaises(RecipeError) as raised:
                corpus_augmentation(path)
        self.assertIn("shadow", str(raised.exception))

    def test_the_corpus_classes_are_read_from_the_corpus_config(self) -> None:
        self.assertEqual(support.recipe().classes, corpus_classes(support.CORPUS_CONFIG))


class TheTrainKwargsAreTheRecipe(unittest.TestCase):
    def test_the_recipe_trains_the_twelve_classes_on_the_staged_corpus(self) -> None:
        recipe = support.recipe()

        kwargs = train_kwargs(recipe, "small", dataset_dir=Path("/staged/corpus"),
                              augmentation=corpus_augmentation(support.CORPUS_CONFIG))

        # The staged corpus is the Roboflow COCO layout (train/, valid/, _annotations.coco.json),
        # which is the layout RF-DETR's `roboflow` builder reads (#67).
        self.assertEqual("roboflow", kwargs["dataset_file"])
        self.assertEqual("/staged/corpus", kwargs["dataset_dir"])
        self.assertEqual(recipe.training.epochs, kwargs["epochs"])
        self.assertEqual(recipe.training.lr, kwargs["lr"])
        self.assertEqual(512, model_kwargs(recipe, "small")["resolution"])
        self.assertEqual(list(recipe.classes), kwargs["class_names"])
        self.assertEqual("albumentations", kwargs["augmentation_backend"])
        self.assertIsInstance(kwargs["aug_config"], dict)
        self.assertEqual(7, len(leaf_transforms(kwargs["aug_config"])))
        self.assertEqual("off", kwargs["multi_scale"])
        self.assertEqual(recipe.probe.max_targets_per_image,
                         kwargs["auto_batch_max_targets_per_image"])

    def test_the_batch_the_probe_settled_on_overrides_the_configs(self) -> None:
        recipe = support.recipe()

        kwargs = train_kwargs(recipe, "nano", batch_size=3)

        self.assertEqual(3, kwargs["batch_size"])
        self.assertEqual(384, model_kwargs(recipe, "nano")["resolution"])

    def test_the_probed_micro_batch_reaches_the_effective_batch_by_accumulation(self) -> None:
        recipe = support.recipe()
        target = recipe.training.auto_batch_target_effective

        # The probe's 4 is a memory answer; the recipe's effective batch is 16, so 4 micro-batches.
        self.assertEqual(4, train_kwargs(recipe, "small", batch_size=4)["grad_accum_steps"])
        self.assertEqual(1, train_kwargs(recipe, "small", batch_size=target)["grad_accum_steps"])
        self.assertEqual(
            recipe.training.grad_accum_steps,
            train_kwargs(recipe, "small", batch_size="auto")["grad_accum_steps"],
            "auto-batch derives its own accumulation, so the config's stands",
        )

    def test_the_recipe_trains_in_the_precision_it_states(self) -> None:
        recipe = support.recipe()

        # fp32 is RF-DETR's `amp_dtype=None`; on the owner's pre-Ampere GPU fp16 autocast measured
        # 3.6x slower (#67).
        self.assertEqual("fp32", recipe.training.amp_dtype)
        self.assertIsNone(train_kwargs(recipe, "small", batch_size=4)["amp_dtype"])

    def test_every_precision_the_config_accepts_is_one_the_recipe_hands_rf_detr(self) -> None:
        recipe = support.recipe()

        for name in AMP_DTYPES:
            with self.subTest(amp_dtype=name):
                config = support.raw_config()
                config["training"]["amp_dtype"] = name
                with tempfile.TemporaryDirectory() as directory:
                    path = support.write_config(Path(directory), config)
                    loaded = load_recipe(path)
                self.assertEqual(AMP_DTYPES[name],
                                 train_kwargs(loaded, "small", batch_size=4)["amp_dtype"])

    def test_the_model_is_built_with_twelve_classes_and_gradient_checkpointing(self) -> None:
        recipe = support.recipe()

        kwargs = model_kwargs(recipe, "nano")

        self.assertEqual(12, kwargs["num_classes"])
        self.assertEqual(384, kwargs["resolution"])
        self.assertTrue(kwargs["gradient_checkpointing"])

    def test_an_unknown_size_is_refused(self) -> None:
        with self.assertRaises(RecipeError) as raised:
            model_kwargs(support.recipe(), "large")

        self.assertIn("small", str(raised.exception))


def export_record(**overrides) -> dict:
    recipe = support.recipe()
    record = {
        "model": {"name": "small", "resolution": 512},
        "classes": list(recipe.classes),
        "background_slot": 12,
        "fp32": {"file": "detector-small.onnx", "sha256": "a" * 64, "bytes": 100},
        "int8": {"file": "detector-small_int8.onnx", "sha256": "b" * 64, "bytes": 30_000_000},
        "quantization": "int8",
        "opset": 17,
        "score_floor": 0.35,
        "calibrated_on": [
            {"board": f"owner-board-{index + 1:02d}", "sha256": "c" * 64} for index in range(20)
        ],
        "input": {"name": "input", "shape": [1, 3, 512, 512]},
        "outputs": {"dets": "dets", "labels": "labels"},
    }
    record.update(overrides)
    return record


def fixture_rows() -> list[dict]:
    return [{
        "board": "01-top-view.jpg",
        "kind": "photograph",
        "set": "spike",
        "squares_right": 64,
        "pieces_right": 32,
        "pieces_total": 32,
        "empty_right": 32,
        "empty_total": 32,
        "unclear": 0,
        "wrong_squares": 0,
        "exactly_right": True,
        "millis": 120,
    }]


def run_record_of(**overrides) -> dict:
    recipe = support.recipe()
    values = {
        "size_name": "small",
        "on_device": "NVIDIA GeForce GTX 1650 Ti",
        "epochs": 30,
        "batch_size": 4,
        "grad_accum_steps": 4,
        "vram_bytes": 3_545_000_000,
        "train_seconds": 4200.5,
        "finished_at": "2026-12-17T00:00:00Z",
        "validation": {"mAP_50_95": 0.62, "mAP_50": 0.85},
        "export": export_record(),
        "fixture_report_path": "build/detector-corpus/fixtures.md",
        "fixture_rows": fixture_rows(),
    }
    values.update(overrides)
    return run_record(recipe, **values)


class WhatARunRecords(unittest.TestCase):
    def test_a_complete_run_record_states_vram_time_map_and_the_fixture_columns(self) -> None:
        record = run_record_of()

        self.assertEqual(3_545_000_000, record["vram_bytes"])
        self.assertEqual(4200.5, record["train_seconds"])
        self.assertEqual(0.62, record["validation"]["mAP_50_95"])
        self.assertEqual(64, record["fixture_report"]["rows"][0]["squares_right"])
        self.assertEqual([1, 3, 512, 512], record["export"]["input"]["shape"])

    def test_a_run_without_its_map_is_refused(self) -> None:
        with self.assertRaises(RecipeError) as raised:
            run_record_of(validation={"mAP_50": 0.85})
        self.assertIn("mAP_50_95", str(raised.exception))

    def test_a_run_without_vram_or_train_time_is_refused(self) -> None:
        with self.assertRaises(RecipeError) as raised:
            run_record_of(vram_bytes=0)
        self.assertIn("vram_bytes", str(raised.exception))

        with self.assertRaises(RecipeError) as raised:
            run_record_of(train_seconds=0.0)
        self.assertIn("train_seconds", str(raised.exception))

    def test_a_run_without_the_fixture_report_rows_is_refused(self) -> None:
        with self.assertRaises(RecipeError) as raised:
            run_record_of(fixture_rows=[])
        self.assertIn("fixture report", str(raised.exception))

    def test_a_fixture_row_missing_one_of_the_apps_columns_is_refused(self) -> None:
        rows = fixture_rows()
        del rows[0]["unclear"]

        with self.assertRaises(RecipeError) as raised:
            run_record_of(fixture_rows=rows)

        self.assertIn("unclear", str(raised.exception))

    def test_a_fixture_row_without_the_totals_its_cells_state_is_refused(self) -> None:
        rows = fixture_rows()
        del rows[0]["pieces_total"]

        with self.assertRaises(RecipeError) as raised:
            run_record_of(fixture_rows=rows)

        self.assertIn("pieces_total", str(raised.exception))

    def test_an_export_without_its_fp32_source_is_refused(self) -> None:
        with self.assertRaises(RecipeError) as raised:
            run_record_of(export=export_record(fp32={"file": "detector-small.onnx"}))
        self.assertIn("FP32", str(raised.exception))

    def test_an_int8_graph_over_the_budget_is_refused(self) -> None:
        record = export_record()
        record["int8"]["bytes"] = 40_000_001
        with self.assertRaises(RecipeError) as raised:
            validate_export_record(support.recipe(), record)
        self.assertIn("budget", str(raised.exception))

    def test_calibration_that_is_not_the_twenty_held_out_photographs_is_refused(self) -> None:
        with self.assertRaises(RecipeError) as raised:
            validate_export_record(support.recipe(), export_record(
                calibrated_on=[{"board": "owner-board-01", "sha256": "c" * 64}]))
        self.assertIn("20", str(raised.exception))

    def test_an_export_input_of_the_wrong_shape_is_refused(self) -> None:
        with self.assertRaises(RecipeError) as raised:
            validate_export_record(support.recipe(), export_record(
                input={"name": "input", "shape": [1, 3, 384, 384]}))
        self.assertIn("512x512", str(raised.exception))

    def test_an_export_missing_one_of_the_two_answers_is_refused(self) -> None:
        with self.assertRaises(RecipeError) as raised:
            validate_export_record(support.recipe(), export_record(
                outputs={"dets": "dets"}))
        self.assertIn("labels", str(raised.exception))

    def test_a_score_floor_that_is_not_a_score_is_refused(self) -> None:
        with self.assertRaises(RecipeError) as raised:
            validate_export_record(support.recipe(), export_record(score_floor=0.0))
        self.assertIn("score_floor", str(raised.exception))

    def test_a_record_naming_no_size_by_name_is_refused_rather_than_raising(self) -> None:
        # A name of the wrong shape is refused by name, not as a TypeError out of a set lookup.
        with self.assertRaises(RecipeError) as raised:
            validate_export_record(support.recipe(), export_record(model={"name": ["small"]}))
        self.assertIn("RF-DETR sizes", str(raised.exception))

        with self.assertRaises(RecipeError) as raised:
            run_record_of(export=export_record(model={"name": ["small"]}))
        self.assertIn("RF-DETR sizes", str(raised.exception))

    def test_a_boolean_is_not_a_run_length(self) -> None:
        with self.assertRaises(RecipeError) as raised:
            run_record_of(epochs=True)
        self.assertIn("epochs", str(raised.exception))

        with self.assertRaises(RecipeError) as raised:
            run_record_of(batch_size=True)
        self.assertIn("batch_size", str(raised.exception))


if __name__ == "__main__":
    unittest.main()
