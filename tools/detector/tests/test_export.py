"""The export's calibration: held-out deployment-domain photographs, pinned by their bytes.

The int8 graph's activation ranges come from the owner's twenty held-out photographs — the corpus's
measurement split, which the corpus builder never trains on. A calibration set that was in training,
is not the pinned bytes, or is missing its annotation is refused before any quantisation happens.
"""
from __future__ import annotations

import hashlib
import tempfile
import unittest
from pathlib import Path

import support
from detector.errors import RecipeError
from detector.export import calibration_photographs, stage_calibration_photographs


class TheCalibrationSet(unittest.TestCase):
    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.repo = support.tiny_held_out_repo(Path(self.directory.name))
        self.recipe = support.recipe()

    def record(self) -> dict:
        import json

        return json.loads((self.repo / "tools/owner-fixtures/held-out.json").read_text())

    def write_record(self, record: dict) -> None:
        support.write_json(self.repo / "tools/owner-fixtures/held-out.json", record)

    def test_the_twenty_held_out_photographs_are_the_calibration_set(self) -> None:
        photographs = calibration_photographs(self.recipe, self.repo)

        self.assertEqual(20, len(photographs))
        self.assertEqual("owner-board-01", photographs[0]["board"])
        data = (self.repo / photographs[0]["file"]).read_bytes()
        self.assertEqual(hashlib.sha256(data).hexdigest(), photographs[0]["sha256"])

    def test_the_staged_calibration_directory_holds_one_copy_of_each(self) -> None:
        staging = self.repo / "build/calibration"

        photographs = stage_calibration_photographs(self.recipe, self.repo, staging)

        self.assertEqual(20, len(list(staging.iterdir())))
        self.assertEqual(
            {(self.repo / entry["file"]).read_bytes() for entry in photographs},
            {path.read_bytes() for path in staging.iterdir()},
        )

    def test_a_photograph_that_is_not_the_pinned_bytes_is_refused(self) -> None:
        (self.repo / "photos/board-07.jpg").write_bytes(b"a different photograph")

        with self.assertRaises(RecipeError) as raised:
            calibration_photographs(self.recipe, self.repo)

        self.assertIn("pinned", str(raised.exception))

    def test_permission_that_is_not_measurement_only_is_refused(self) -> None:
        record = self.record()
        record["permission"]["training"] = "permitted"
        self.write_record(record)

        with self.assertRaises(RecipeError) as raised:
            calibration_photographs(self.recipe, self.repo)

        self.assertIn("measurement-only", str(raised.exception))

    def test_a_calibration_photograph_missing_from_the_measurement_split_is_refused(self) -> None:
        annotation = support.json.loads(
            (self.repo / "tools/detector-corpus/held-out-annotations.json").read_text())
        annotation["images"] = [
            image for image in annotation["images"] if image["file_name"] != "photos/board-03.jpg"
        ]
        support.write_json(
            self.repo / "tools/detector-corpus/held-out-annotations.json", annotation)

        with self.assertRaises(RecipeError) as raised:
            calibration_photographs(self.recipe, self.repo)

        self.assertIn("measurement split", str(raised.exception))

    def test_a_calibration_photograph_that_is_also_a_training_photograph_is_refused(self) -> None:
        train = self.recipe.training.corpus_dir
        support.write_json(self.repo / train / "train/_annotations.coco.json", {"images": []})
        (self.repo / train / "train/board-05.jpg").write_bytes(b"trained on")

        with self.assertRaises(RecipeError) as raised:
            calibration_photographs(self.recipe, self.repo)

        self.assertIn("training photograph", str(raised.exception))

    def test_a_record_holding_another_number_of_boards_is_refused(self) -> None:
        record = self.record()
        record["boards"] = record["boards"][:19]
        self.write_record(record)

        with self.assertRaises(RecipeError) as raised:
            calibration_photographs(self.recipe, self.repo)

        self.assertIn("20", str(raised.exception))

    def test_the_committed_repository_calibrates_on_the_twenty_held_out_photographs(self) -> None:
        photographs = calibration_photographs(self.recipe, support.REPO)

        self.assertEqual(20, len(photographs))
        self.assertTrue(all(entry["board"].startswith("owner-board-") for entry in photographs))
        self.assertEqual(len({entry["sha256"] for entry in photographs}), 20)


if __name__ == "__main__":
    unittest.main()
