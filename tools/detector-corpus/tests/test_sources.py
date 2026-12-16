"""Reading the two source archives: what an image is, and what its boxes say.

A source archive is foreign data — a tar.gz of YOLO labels, a zip of Roboflow COCO — and the tests
here are about reading it faithfully: dimensions from the bytes, boxes in pixels, and a refusal that
names the archive when it is not the shape the config says it is.
"""
from __future__ import annotations

import io
import json
import tarfile
import tempfile
import unittest
import zipfile
from pathlib import Path

import support
from detector_corpus import CorpusError
from detector_corpus.sources import RoboflowCocoArchive, YoloTarArchive, image_size

FIXTURE = support.TOOL.parent / "recogniser-spike" / "fixtures" / "01-top-view.jpg"


class ImageSizes(unittest.TestCase):
    def test_a_png_states_its_size(self) -> None:
        self.assertEqual(image_size(io.BytesIO(support.png_bytes(7, 3))), (7, 3))

    def test_a_jpeg_states_its_size(self) -> None:
        self.assertEqual(image_size(io.BytesIO(support.jpeg_bytes(2048, 1371))), (2048, 1371))

    def test_a_real_photograph_states_its_size(self) -> None:
        with FIXTURE.open("rb") as stream:
            self.assertEqual(image_size(stream), (1280, 1280))

    def test_a_file_that_is_not_an_image_is_refused(self) -> None:
        with self.assertRaises(CorpusError) as raised:
            image_size(io.BytesIO(b"not an image"))
        self.assertIn("JPEG", str(raised.exception))


class TheAcapitaniArchive(unittest.TestCase):
    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        self.archive = support.acapitani_archive(
            self.root / "acapitani.tar.gz",
            images={
                "G006_IMG003.jpg": support.jpeg_bytes(200, 100),
                "G006_IMG004.jpg": support.jpeg_bytes(50, 50),
                "G047_IMG009.png": support.png_bytes(40, 20),
                "c691c519-alto_22.jpg": support.jpeg_bytes(10, 10),
            },
            labels={
                "G006_IMG003": [(0, 0.5, 0.5, 0.2, 0.4), (6, 0.25, 0.125, 0.1, 0.2)],
                "G006_IMG004": [],
                "G047_IMG009": [(12, 0.5, 0.5, 1.0, 1.0)],
            },
            split_of={"G047_IMG009.png": "val"},
        )

    def test_reads_every_image_with_its_size_and_boxes_in_pixels(self) -> None:
        images = {image.name: image for image in YoloTarArchive(self.archive).scan()}
        self.assertEqual(sorted(images), ["G006_IMG003.jpg", "G006_IMG004.jpg", "G047_IMG009.png",
                                          "c691c519-alto_22.jpg"])
        first = images["G006_IMG003.jpg"]
        self.assertEqual((first.width, first.height), (200, 100))
        self.assertEqual(first.boxes[0].source_class, "0")
        self.assertEqual(first.boxes[0].bbox, (80.0, 30.0, 40.0, 40.0))
        self.assertEqual(first.boxes[1].source_class, "6")
        self.assertEqual(images["c691c519-alto_22.jpg"].boxes, ())

    def test_ignores_the_sources_own_split_directories(self) -> None:
        images = {image.name: image for image in YoloTarArchive(self.archive).scan()}
        self.assertEqual(images["G047_IMG009.png"].boxes[0].source_class, "12")

    def test_copies_the_bytes_and_reports_their_sha256(self) -> None:
        archive = YoloTarArchive(self.archive)
        member = next(image.member for image in archive.scan()
                      if image.name == "G006_IMG003.jpg")
        destination = self.root / "copied.jpg"
        digests = archive.copy_images({member: destination})
        self.assertEqual(destination.read_bytes(), support.jpeg_bytes(200, 100))
        self.assertEqual(digests, {member: support.sha256(support.jpeg_bytes(200, 100))})

    def test_a_label_without_its_image_is_refused(self) -> None:
        archive = support.acapitani_archive(
            self.root / "orphan.tar.gz",
            images={"G001_IMG001.jpg": support.jpeg_bytes(2, 2)},
            labels={"G001_IMG001": [], "G001_IMG002": [(0, 0.5, 0.5, 0.1, 0.1)]})
        with self.assertRaises(CorpusError) as raised:
            YoloTarArchive(archive).scan()
        self.assertIn("G001_IMG002", str(raised.exception))

    def test_a_label_that_is_not_five_numbers_is_refused(self) -> None:
        path = self.root / "malformed.tar.gz"
        with tarfile.open(path, "w:gz") as tar:
            support.add_bytes(tar, "dataset/images/train/a.jpg", support.jpeg_bytes(4, 4))
            support.add_bytes(tar, "dataset/labels/train/a.txt", b"0 0.5 0.5 oops\n")
        with self.assertRaises(CorpusError) as raised:
            YoloTarArchive(path).scan()
        self.assertIn("a.txt", str(raised.exception))


class TheRoboflowArchive(unittest.TestCase):
    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        self.archive = support.roboflow_archive(
            self.root / "roboflow.zip",
            splits={
                "train": {"IMG_0001.jpg": (support.jpeg_bytes(400, 200),
                                           [[100, 50, 20, 40], [10, 10, 5, 5]])},
                "valid": {"IMG_0002.jpg": (support.jpeg_bytes(400, 200), [[1, 2, 3, 4]])},
                "test": {"IMG_0003.jpg": (support.jpeg_bytes(400, 200), [])},
            },
            categories=["white-pawn", "black-pawn", "bishop", "chess-pieces"],
            boxes={
                "IMG_0001.jpg": [("white-pawn", [100, 50, 20, 40]),
                                 ("black-pawn", [10, 10, 5, 5])],
                "IMG_0002.jpg": [("bishop", [1, 2, 3, 4])],
            },
        )

    def test_reads_all_three_splits_with_their_category_names_and_pixel_boxes(self) -> None:
        images = {image.name: image for image in RoboflowCocoArchive(self.archive).scan()}
        self.assertEqual(sorted(images), ["IMG_0001.jpg", "IMG_0002.jpg", "IMG_0003.jpg"])
        first = images["IMG_0001.jpg"]
        self.assertEqual((first.width, first.height), (400, 200))
        self.assertEqual([(box.source_class, box.bbox) for box in first.boxes],
                         [("white-pawn", (100.0, 50.0, 20.0, 40.0)),
                          ("black-pawn", (10.0, 10.0, 5.0, 5.0))])
        self.assertEqual([box.source_class for box in images["IMG_0002.jpg"].boxes], ["bishop"])
        self.assertEqual(images["IMG_0003.jpg"].boxes, ())

    def test_a_zip_that_is_not_a_coco_export_is_refused(self) -> None:
        path = self.root / "something.zip"
        with zipfile.ZipFile(path, "w") as archive:
            archive.writestr("readme.txt", "not a dataset")
        with self.assertRaises(CorpusError) as raised:
            RoboflowCocoArchive(path).scan()
        self.assertIn("_annotations.coco.json", str(raised.exception))

    def test_a_coco_export_whose_image_does_not_match_its_record_is_refused(self) -> None:
        path = self.root / "lying.zip"
        with zipfile.ZipFile(path, "w") as archive:
            archive.writestr("train/IMG.jpg", support.jpeg_bytes(10, 10))
            archive.writestr("train/_annotations.coco.json", json.dumps({
                "categories": [{"id": 0, "name": "white-pawn"}],
                "images": [{"id": 0, "file_name": "IMG.jpg", "width": 400, "height": 400}],
                "annotations": [],
            }))
        with self.assertRaises(CorpusError) as raised:
            RoboflowCocoArchive(path).scan()
        self.assertIn("IMG.jpg", str(raised.exception))


if __name__ == "__main__":
    unittest.main()
