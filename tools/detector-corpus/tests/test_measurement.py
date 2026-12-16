"""The measurement split: the owner's own boards, staged beside the corpus and never trained on.

Issue #65 asks for the twenty photographs in the corpus as a held-out measurement split, annotated
across the twelve classes, with the owner's written permission recorded beside them. These are those
criteria as tests: the photographs and their boxes are staged with the corpus, the record they rest
on is refused when it disagrees with itself, and a photograph of one of those boards cannot land in
training even when a public source contains it.
"""
from __future__ import annotations

import json
import unittest
from pathlib import Path

import support
from detector_corpus import CorpusError
from test_build import CorpusCase


class MeasurementCase(CorpusCase):
    """The corpus tests' repository, with the held-out record and annotation in reach."""

    def setUp(self) -> None:
        super().setUp()
        self.acapitani, self.roboflow = self.make_archives()
        self.held_out = self.repo / "held-out"

    def record(self) -> dict:
        return json.loads((self.held_out / "record.json").read_text())

    def annotation(self) -> dict:
        return json.loads((self.held_out / "annotations.json").read_text())

    def write(self, path: Path, value: dict) -> None:
        path.write_text(json.dumps(value, indent=1))

    def build_here(self) -> dict:
        return self.build(self.write_config(),
                          {"acapitani": self.acapitani,
                           "roboflow-chess-pieces": self.roboflow})


class WhatTheMeasurementSplitHolds(MeasurementCase):
    def setUp(self) -> None:
        super().setUp()
        self.summary = self.build_here()

    def test_the_held_out_photographs_are_staged_beside_the_corpus(self) -> None:
        staged = self.out / "measurement"
        self.assertTrue((staged / "owner-board-02.jpg").is_file(),
                        "the held-out photograph is not staged with the corpus")
        self.assertEqual(
            self.held_out_board,
            (staged / "owner-board-02.jpg").read_bytes(),
            "the staged photograph is not the bytes the record pinned",
        )

    def test_the_staged_annotation_holds_every_box_in_the_twelve_classes(self) -> None:
        catalogue = json.loads((self.out / "measurement" / "_annotations.coco.json").read_text())

        self.assertEqual([entry["name"] for entry in catalogue["categories"]],
                         support.PACKAGES)
        self.assertEqual(1, len(catalogue["images"]))
        self.assertEqual(1, len(catalogue["annotations"]))
        self.assertEqual(0, catalogue["annotations"][0]["category_id"])
        self.assertEqual("owner-board-02.jpg", catalogue["images"][0]["file_name"])

    def test_the_corpus_records_the_split_and_the_permission_it_rests_on(self) -> None:
        corpus = self.corpus()

        self.assertEqual(1, corpus["splits"]["measurement"]["images"])
        self.assertEqual(1, corpus["splits"]["measurement"]["boxes"])
        self.assertEqual("held-out/record.json", corpus["held_out"]["record"])
        self.assertEqual("held-out/annotations.json", corpus["held_out"]["annotation"])
        self.assertEqual("held-out/permission.md", corpus["held_out"]["permission"])

    def test_a_public_photograph_of_a_held_out_board_cannot_train(self) -> None:
        images = dict(self.acapitani_images)
        images["G011_IMG001.jpg"] = self.held_out_board
        labels = dict(self.acapitani_labels)
        labels["G011_IMG001"] = [(0, 0.5, 0.5, 0.2, 0.2)]
        acapitani = support.acapitani_archive(
            self.downloads / "acapitani-again.tar.gz", images=images, labels=labels)

        summary = self.build(self.write_config(), {"acapitani": acapitani,
                                                  "roboflow-chess-pieces": self.roboflow})

        self.assertEqual(["acapitani-G011_IMG001.jpg"],
                         summary["excluded"]["measurement_boards"])
        self.assertNotIn("acapitani-G011_IMG001.jpg", self.images())


class Refusals(MeasurementCase):
    def test_a_held_out_board_with_no_boxes_is_refused(self) -> None:
        annotation = self.annotation()
        annotation["annotations"] = []
        self.write(self.held_out / "annotations.json", annotation)

        with self.assertRaises(CorpusError) as raised:
            self.build_here()
        self.assertIn("has no boxes", str(raised.exception))

    def test_a_box_for_a_board_the_record_does_not_hold_out_is_refused(self) -> None:
        annotation = self.annotation()
        annotation["images"].append({"id": 99, "file_name": "held-out/boards/stranger.jpg",
                                     "width": 80, "height": 60})
        self.write(self.held_out / "annotations.json", annotation)

        with self.assertRaises(CorpusError) as raised:
            self.build_here()
        self.assertIn("is annotated but is not one of the boards", str(raised.exception))

    def test_an_annotation_in_other_classes_is_refused(self) -> None:
        annotation = self.annotation()
        annotation["categories"][0]["name"] = "bishop"
        self.write(self.held_out / "annotations.json", annotation)

        with self.assertRaises(CorpusError) as raised:
            self.build_here()
        self.assertIn("not the corpus's twelve", str(raised.exception))

    def test_a_box_outside_the_photograph_is_refused(self) -> None:
        annotation = self.annotation()
        annotation["annotations"][0]["bbox"] = [500, 500, 10, 10]
        self.write(self.held_out / "annotations.json", annotation)

        with self.assertRaises(CorpusError) as raised:
            self.build_here()
        self.assertIn("outside the photograph", str(raised.exception))

    def test_an_annotation_of_another_size_is_refused(self) -> None:
        annotation = self.annotation()
        annotation["images"][0]["width"] = 640
        self.write(self.held_out / "annotations.json", annotation)

        with self.assertRaises(CorpusError) as raised:
            self.build_here()
        self.assertIn("the record says", str(raised.exception))

    def test_a_photograph_that_is_not_the_bytes_pinned_is_refused(self) -> None:
        record = self.record()
        record["boards"][0]["sha256"] = "0" * 64
        self.write(self.held_out / "record.json", record)

        with self.assertRaises(CorpusError) as raised:
            self.build_here()
        self.assertIn("is not the bytes the held-out record pinned", str(raised.exception))

    def test_a_permission_that_permits_training_is_refused(self) -> None:
        record = self.record()
        record["permission"]["training"] = "permitted"
        self.write(self.held_out / "record.json", record)

        with self.assertRaises(CorpusError) as raised:
            self.build_here()
        self.assertIn("are measurement-only", str(raised.exception))

    def test_a_record_that_names_no_permission_is_refused(self) -> None:
        record = self.record()
        record["permission"] = {}
        self.write(self.held_out / "record.json", record)

        with self.assertRaises(CorpusError) as raised:
            self.build_here()
        self.assertIn("where the owner's written permission is", str(raised.exception))

    def test_a_record_with_no_boards_is_refused(self) -> None:
        record = self.record()
        record["boards"] = []
        self.write(self.held_out / "record.json", record)

        with self.assertRaises(CorpusError) as raised:
            self.build_here()
        self.assertIn("has no boards", str(raised.exception))

    def test_a_build_that_refuses_writes_nothing(self) -> None:
        record = self.record()
        record["boards"] = []
        self.write(self.held_out / "record.json", record)

        with self.assertRaises(CorpusError):
            self.build_here()
        self.assertFalse(self.out.exists(), "a refused build left a corpus behind")


if __name__ == "__main__":
    unittest.main()
