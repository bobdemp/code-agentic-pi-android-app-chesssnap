"""The recipe's config: the twelve classes, the Apache-2.0 detector, the sizes and the metrics.

The spec names each of these, so each is held here: the class slots in the app's own order, RF-DETR
Small at 512 then Nano at 384, no Ultralytics or YOLO anywhere, and the metrics a run records.
"""
from __future__ import annotations

import re
import tempfile
import unittest
from pathlib import Path

import support
from detector.config import CLASSES, FIXTURE_COLUMNS, load_recipe
from detector.errors import RecipeError


class TheCommittedRecipe(unittest.TestCase):
    def test_the_recipe_loads_with_the_twelve_classes_in_the_apps_slot_order(self) -> None:
        recipe = support.recipe()

        self.assertEqual(CLASSES, recipe.classes)
        self.assertEqual(12, len(recipe.classes))
        self.assertEqual(12, recipe.background_slot)
        self.assertEqual(("small", 512), (recipe.sizes[0].name, recipe.sizes[0].resolution))
        self.assertEqual(("nano", 384), (recipe.sizes[1].name, recipe.sizes[1].resolution))

    def test_the_training_code_is_rf_detr_apache_2_0_and_nothing_yolo(self) -> None:
        recipe = support.recipe()

        self.assertEqual("RF-DETR", recipe.model_family)
        self.assertEqual("Apache-2.0", recipe.model_licence)
        text = (support.CONFIG.read_text() + recipe.model_code + recipe.model_source).lower()
        for forbidden in ("ultralytics", "yolo"):
            self.assertNotIn(forbidden, text, f"the recipe names {forbidden}")
        self.assertTrue(all(size.python_class.startswith("RFDETR") for size in recipe.sizes))

    def test_the_fixture_classes_are_the_apps_detector_classes_in_order(self) -> None:
        det = (support.REPO / "app/src/main/java/com/chesssnap/recognition/PieceDetector.kt").read_text()
        block = det.split("val PIECES: List<Piece> = listOf(", 1)[1].split("BACKGROUND", 1)[0]
        names = re.findall(r"Piece\(Color\.(\w+), PieceType\.(\w+)\)", block)
        app = [f"{colour.lower()}-{kind.lower()}" for colour, kind in names]

        self.assertEqual(app, list(CLASSES),
                         "the app's detector slot order and the recipe's classes must agree")

    def test_the_corpus_classes_are_the_recipe_classes(self) -> None:
        corpus = support.json.loads(support.CORPUS_CONFIG.read_text())

        self.assertEqual(tuple(corpus["classes"]), support.recipe().classes)

    def test_the_metrics_a_run_records_are_vram_time_map_and_the_fixture_columns(self) -> None:
        recipe = support.recipe()

        for metric in ("vram_bytes", "train_seconds", "mAP_50_95", "mAP_50"):
            self.assertIn(metric, recipe.run_metrics)
        self.assertEqual(FIXTURE_COLUMNS, recipe.fixture_columns)
        self.assertEqual(
            ("squares_right", "pieces_right", "empty_right", "unclear", "wrong_squares",
             "exactly_right", "millis"),
            recipe.fixture_columns,
        )

    def test_the_export_is_int8_within_budget_calibrated_on_the_held_out_photos(self) -> None:
        export = support.recipe().export

        self.assertEqual("onnx", export.format)
        self.assertEqual("int8", export.quantization)
        self.assertLessEqual(export.max_bytes, 40_000_000)
        self.assertEqual("measurement", export.calibration.split)
        self.assertEqual(20, export.calibration.count)

    def test_the_probe_states_the_four_gigabyte_gpu_and_the_fallback(self) -> None:
        probe = support.recipe().probe

        self.assertEqual(4 * 1024 ** 3, probe.vram_bytes)
        self.assertTrue(probe.gradient_checkpointing)
        self.assertIn("larger", probe.fallback)
        self.assertIn("GPU", probe.fallback)


class TheConfigRefusesWhatTheSpecRulesOut(unittest.TestCase):
    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)

    def refused(self, changes: dict) -> str:
        config = support.raw_config()
        for key, value in changes.items():
            target = config
            parts = key.split(".")
            for part in parts[:-1]:
                target = target[part]
            target[parts[-1]] = value
        path = support.write_config(Path(self.directory.name), config)
        with self.assertRaises(RecipeError) as raised:
            load_recipe(path)
        return str(raised.exception)

    def test_a_piece_in_another_slot_is_refused(self) -> None:
        swapped = list(support.raw_config()["classes"])
        swapped[0], swapped[1] = swapped[1], swapped[0]

        message = self.refused({"classes": swapped})

        self.assertIn("slot order", message)

    def test_a_missing_piece_is_refused(self) -> None:
        message = self.refused({"classes": support.raw_config()["classes"][:11]})

        self.assertIn("missing", message)

    def test_a_background_slot_off_the_end_is_refused(self) -> None:
        message = self.refused({"background_slot": 0})

        self.assertIn("background_slot", message)

    def test_ultralytics_or_yolo_code_is_refused(self) -> None:
        for forbidden in ("ultralytics", "yolov8"):
            with self.subTest(forbidden=forbidden):
                message = self.refused({"model.code": forbidden})
                self.assertIn("AGPL", message)

    def test_a_model_that_is_not_rf_detr_is_refused(self) -> None:
        message = self.refused({"model.family": "DETR-ResNet50"})

        self.assertIn("RF-DETR", message)

    def test_ultralytics_named_anywhere_in_the_config_is_refused(self) -> None:
        message = self.refused({"framework": "ultralytics"})

        self.assertIn("AGPL", message)

    def test_a_licence_other_than_apache_2_0_is_refused(self) -> None:
        message = self.refused({"model.licence": "AGPL-3.0"})

        self.assertIn("Apache-2.0", message)

    def test_only_small_then_nano_at_their_resolutions_are_accepted(self) -> None:
        message = self.refused({"model.sizes": [
            {"name": "nano", "class": "RFDETRNano", "resolution": 384},
            {"name": "small", "class": "RFDETRSmall", "resolution": 512},
        ]})
        self.assertIn("Small at 512 then Nano at 384", message)

        message = self.refused({"model.sizes": [
            {"name": "small", "class": "RFDETRSmall", "resolution": 500},
            {"name": "nano", "class": "RFDETRNano", "resolution": 384},
        ]})
        self.assertIn("multiple of 32", message)

    def test_a_run_metric_the_spec_names_cannot_be_dropped(self) -> None:
        message = self.refused({"metrics.run": ["vram_bytes", "train_seconds", "mAP_50_95"]})

        self.assertIn("mAP_50", message)

    def test_a_fixture_report_column_the_app_states_cannot_be_dropped(self) -> None:
        message = self.refused({"metrics.fixture_report": [
            "squares_right", "pieces_right", "empty_right", "unclear", "millis",
        ]})

        self.assertIn("fixture_report", message)

    def test_an_export_over_the_size_budget_is_refused(self) -> None:
        message = self.refused({"export.max_bytes": 60_000_000})

        self.assertIn("40000000", message)

    def test_calibration_on_the_training_split_is_refused(self) -> None:
        message = self.refused({"export.calibration.split": "train"})

        self.assertIn("held-out", message)

    def test_a_fallback_that_is_not_a_larger_gpu_is_refused(self) -> None:
        message = self.refused({"probe.fallback": "train the occupancy classifier instead"})

        self.assertIn("larger or cloud GPU", message)

    def test_the_corpus_layout_rf_detr_reads_is_the_one_the_builder_writes(self) -> None:
        # The builder writes the Roboflow COCO layout (train/, valid/, _annotations.coco.json);
        # RF-DETR's `coco` builder would want train2017/ and annotations/instances_train2017.json.
        message = self.refused({"training.dataset_file": "coco"})

        self.assertIn("roboflow", message)

    def test_a_precision_the_recipe_does_not_train_in_is_refused(self) -> None:
        message = self.refused({"training.amp_dtype": "int8"})

        self.assertIn("amp_dtype", message)


if __name__ == "__main__":
    unittest.main()
