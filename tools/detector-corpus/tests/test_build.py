"""Building the corpus: one twelve-class COCO dataset from the two sources, split by board.

These are the acceptance criteria as tests: exactly the twelve classes, the ambiguous bishop
remapped or its photograph excluded, splits grouped so no board is on both sides, the measurement
boards out, and a missing hand-off or a failed build leaving no corpus behind.
"""
from __future__ import annotations

import hashlib
import json
import os
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

import support
from detector_corpus import CorpusError, HandoffNeeded, build_corpus, load_config
from detector_corpus import archives as archives_module
from detector_corpus.splitting import split_for

PYTHON = sys.executable
CLI = support.TOOL / "build_corpus.py"


class CorpusCase(unittest.TestCase):
    """A repository of records, a staging area, and two source archives of the real shape."""

    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)
        self.repo = self.root / "repo"
        self.staging = self.root / "staging"
        self.downloads = self.staging / "downloads"
        self.downloads.mkdir(parents=True)
        self.out = self.staging / "corpus"

        self.measurement_board = support.jpeg_bytes(64, 48, "a measurement board")
        self.permitted_board = support.jpeg_bytes(32, 24, "a permitted owner board")
        support.write_manifest_boards(self.repo,
                                      boards={"01-top-view.jpg": self.measurement_board},
                                      owner_permitted={"permitted.jpg": self.permitted_board})
        self.held_out_board = support.jpeg_bytes(80, 60, "a held-out owner board")
        support.write_held_out(self.repo, {"held-out-1.jpg": self.held_out_board})

        self.acapitani_images = {
            **{f"G{index:03d}_IMG001.jpg": support.jpeg_bytes(100, 100, f"G{index:03d}_IMG001")
               for index in range(1, 11)},
            "G001_IMG001.jpg": support.jpeg_bytes(200, 100, "G001_IMG001"),
            "G001_IMG002.jpg": support.jpeg_bytes(100, 100, "G001_IMG002"),
        }
        self.acapitani_labels = {
            "G001_IMG001": [(0, 0.5, 0.5, 0.2, 0.4), (12, 0.5, 0.5, 1.0, 1.0)],
            "G001_IMG002": [(1, 0.5, 0.5, 0.2, 0.2)],
            "G002_IMG001": [],
            "G003_IMG001": [(2, 0.5, 0.5, 0.2, 0.2)],
            "G004_IMG001": [(3, 0.5, 0.5, 0.2, 0.2)],
            "G005_IMG001": [(4, 0.5, 0.5, 0.2, 0.2)],
            "G006_IMG001": [(5, 0.5, 0.5, 0.2, 0.2)],
            "G007_IMG001": [(6, 0.5, 0.5, 0.2, 0.2)],
            "G008_IMG001": [(7, 0.5, 0.5, 0.2, 0.2)],
            "G009_IMG001": [(8, 0.5, 0.5, 0.2, 0.2)],
            "G010_IMG001": [(9, 0.5, 0.5, 0.2, 0.2)],
        }
        self.roboflow_splits = {
            "train": {
                "IMG_A.jpg": (support.jpeg_bytes(400, 200, "IMG_A"), []),
                "IMG_B.jpg": (support.jpeg_bytes(400, 200, "IMG_B"), []),
            },
            "valid": {"IMG_C.jpg": (support.jpeg_bytes(400, 200, "IMG_C"), [])},
            "test": {"IMG_D.jpg": (support.jpeg_bytes(400, 200, "IMG_D"), [])},
        }
        self.roboflow_categories = ["white-pawn", "black-pawn", "bishop", "chess-pieces",
                                    "white-king", "black-rook", "white-queen"]
        self.roboflow_boxes = {
            "IMG_A.jpg": [("white-king", [10, 10, 20, 20]),
                          ("black-pawn", [100, 50, 20, 40])],
            "IMG_B.jpg": [("white-pawn", [10, 10, 20, 20]),
                          ("bishop", [30, 40, 50, 60])],
            "IMG_C.jpg": [("white-king", [10, 10, 20, 20]),
                          ("black-rook", [30, 30, 20, 20]),
                          ("bishop", [50, 50, 20, 20])],
            "IMG_D.jpg": [("chess-pieces", [0, 0, 400, 200]),
                          ("white-queen", [200, 100, 40, 40])],
        }

    def make_archives(self, acapitani_images=None, acapitani_labels=None,
                      roboflow_splits=None, roboflow_boxes=None,
                      roboflow_path: Path | None = None) -> tuple[Path, Path]:
        acapitani = support.acapitani_archive(
            self.downloads / "acapitani.tar.gz",
            images=acapitani_images or self.acapitani_images,
            labels=acapitani_labels or self.acapitani_labels)
        roboflow = support.roboflow_archive(
            roboflow_path or self.downloads / "roboflow.zip",
            splits=roboflow_splits or self.roboflow_splits,
            categories=self.roboflow_categories,
            boxes=roboflow_boxes or self.roboflow_boxes)
        return acapitani, roboflow

    def write_config(self, **changes) -> Path:
        config = support.corpus_config()
        config["splits"] = {"valid_fraction": 0.5, "seed": "tests"}
        config.update(changes)
        return support.write_json(self.root / "config.json", config)

    def build(self, config_path: Path, archives: dict[str, Path], **overrides):
        return build_corpus(config_path, self.staging, repo_root=self.repo,
                            archives=archives, **overrides)

    def corpus(self) -> dict:
        return json.loads((self.out / "corpus.json").read_text())

    def split(self, name: str) -> dict:
        return json.loads((self.out / name / "_annotations.coco.json").read_text())

    def images(self) -> dict[str, dict]:
        """Every image in the corpus, by its output file name, with its split."""
        found = {}
        for name in ("train", "valid"):
            catalogue = self.split(name)
            for entry in catalogue["images"]:
                found[entry["file_name"]] = {**entry, "split": name}
        return found

    def boxes_of(self, file_name: str) -> list[dict]:
        entry = self.images()[file_name]
        catalogue = self.split(entry["split"])
        return [annotation for annotation in catalogue["annotations"]
                if annotation["image_id"] == entry["id"]]


class WhatTheCorpusHolds(CorpusCase):
    def setUp(self) -> None:
        super().setUp()
        self.acapitani, self.roboflow = self.make_archives()
        self.summary = self.build(self.write_config(),
                                  {"acapitani": self.acapitani,
                                   "roboflow-chess-pieces": self.roboflow})

    def test_holds_exactly_the_twelve_classes(self) -> None:
        expected = list(load_config(support.TOOL / "config.json").classes)
        for split in ("train", "valid"):
            with self.subTest(split=split):
                categories = self.split(split)["categories"]
                self.assertEqual([entry["name"] for entry in categories], expected)
                self.assertEqual([entry["id"] for entry in categories],
                                 list(range(0, len(expected))))

    def test_puts_every_board_in_one_split(self) -> None:
        for group in ("G001", "G002", "G005"):
            with self.subTest(board=group):
                splits = {name: found["split"] for name, found in self.images().items()
                          if name.startswith(f"acapitani-{group}")}
                self.assertEqual(len(set(splits.values())), 1, splits)

    def test_has_both_a_training_and_a_validation_split(self) -> None:
        self.assertEqual({entry["split"] for entry in self.images().values()},
                         {"train", "valid"})
        self.assertGreater(self.summary["splits"]["train"]["images"], 0)
        self.assertGreater(self.summary["splits"]["valid"]["images"], 0)
        self.assertEqual(self.summary["splits"]["train"]["images"]
                         + self.summary["splits"]["valid"]["images"], len(self.images()))

    def test_writes_each_image_beside_the_annotation_that_names_it(self) -> None:
        sizes = {"G001_IMG001.jpg": (200, 100)}
        for name, entry in self.images().items():
            with self.subTest(image=name):
                self.assertTrue((self.out / entry["split"] / name).is_file())
                self.assertEqual((entry["width"], entry["height"]),
                                 (400, 200) if name.startswith("roboflow")
                                 else sizes.get(name.removeprefix("acapitani-"), (100, 100)))

    def test_prefixes_each_image_with_its_source(self) -> None:
        names = set(self.images())
        self.assertIn("acapitani-G001_IMG001.jpg", names)
        self.assertIn("roboflow-chess-pieces-IMG_A.jpg", names)

    def test_writes_the_boxes_in_pixels(self) -> None:
        boxes = self.boxes_of("acapitani-G001_IMG001.jpg")
        self.assertEqual([(annotation["bbox"], annotation["category_id"]) for annotation in boxes],
                         [([80.0, 30.0, 40.0, 40.0], 0)])

    def test_remaps_the_generic_bishop_where_the_photograph_says_its_colour(self) -> None:
        white_pawn, white_bishop = 0, 2
        boxes = self.boxes_of("roboflow-chess-pieces-IMG_B.jpg")
        self.assertEqual(sorted(annotation["category_id"] for annotation in boxes),
                         sorted([white_pawn, white_bishop]))

    def test_excludes_the_photograph_whose_bishop_has_no_colour(self) -> None:
        self.assertNotIn("roboflow-chess-pieces-IMG_C.jpg", self.images())
        self.assertEqual(self.corpus()["excluded"]["ambiguous_colour"],
                         ["roboflow-chess-pieces-IMG_C.jpg"])

    def test_drops_the_classes_the_config_maps_to_nothing(self) -> None:
        self.assertEqual(self.corpus()["sources"][0]["dropped"], {"12": 1})
        self.assertEqual(self.corpus()["sources"][1]["dropped"], {"chess-pieces": 1})

    def test_records_the_sources_their_licences_and_the_archives(self) -> None:
        sources = self.corpus()["sources"]
        self.assertEqual([source["id"] for source in sources],
                         ["acapitani", "roboflow-chess-pieces"])
        self.assertEqual([source["licence"] for source in sources], ["MIT", "CC BY 4.0"])
        self.assertEqual(sources[0]["archive_sha256"],
                         hashlib.sha256(self.acapitani.read_bytes()).hexdigest())
        licences = self.split("train")["licenses"]
        self.assertEqual([licence["name"] for licence in licences], ["MIT", "CC BY 4.0"])

    def test_records_the_seven_augmentations(self) -> None:
        self.assertEqual(sorted(self.corpus()["augmentation"]), sorted(support.AUGMENTATIONS))

    def test_leaves_no_partial_corpus_behind(self) -> None:
        leftovers = [path.name for path in self.staging.iterdir()
                     if path.name not in ("downloads", "corpus")]
        self.assertEqual(leftovers, [])


class TheMeasurementBoards(CorpusCase):
    def test_stay_out_of_the_corpus_and_are_recorded_as_kept_out(self) -> None:
        images = dict(self.acapitani_images)
        images["G011_IMG001.jpg"] = self.measurement_board
        labels = dict(self.acapitani_labels)
        labels["G011_IMG001"] = [(0, 0.5, 0.5, 0.2, 0.2)]
        acapitani, roboflow = self.make_archives(acapitani_images=images,
                                                 acapitani_labels=labels)
        self.build(self.write_config(), {"acapitani": acapitani,
                                         "roboflow-chess-pieces": roboflow})
        self.assertNotIn("acapitani-G011_IMG001.jpg", self.images())
        self.assertEqual(self.corpus()["excluded"]["measurement_boards"],
                         ["acapitani-G011_IMG001.jpg"])

    def test_an_owner_board_whose_permission_is_only_claimed_stays_out(self) -> None:
        images = dict(self.acapitani_images)
        images["G011_IMG001.jpg"] = self.permitted_board
        labels = dict(self.acapitani_labels)
        labels["G011_IMG001"] = [(0, 0.5, 0.5, 0.2, 0.2)]
        repo_manifest = json.loads((self.repo / "owner" / "manifest.json").read_text())
        for fixture in repo_manifest["fixtures"]:
            if fixture["id"] == "permitted-0":
                del fixture["provenance"]["written_permission"]
        (self.repo / "owner" / "manifest.json").write_text(json.dumps(repo_manifest))
        acapitani, roboflow = self.make_archives(acapitani_images=images,
                                                 acapitani_labels=labels)
        self.build(self.write_config(), {"acapitani": acapitani,
                                         "roboflow-chess-pieces": roboflow})
        self.assertNotIn("acapitani-G011_IMG001.jpg", self.images())

    def test_an_owner_board_with_written_permission_may_train(self) -> None:
        images = dict(self.acapitani_images)
        images["G011_IMG001.jpg"] = self.permitted_board
        labels = dict(self.acapitani_labels)
        labels["G011_IMG001"] = [(0, 0.5, 0.5, 0.2, 0.2)]
        acapitani, roboflow = self.make_archives(acapitani_images=images,
                                                 acapitani_labels=labels)
        self.build(self.write_config(), {"acapitani": acapitani,
                                         "roboflow-chess-pieces": roboflow})
        self.assertIn("acapitani-G011_IMG001.jpg", self.images())


class TheHandOff(CorpusCase):
    def test_is_decided_before_the_other_archive_is_downloaded(self) -> None:
        acapitani, _ = self.make_archives(roboflow_path=self.root / "somewhere-else.zip")
        acapitani.unlink()
        with self.assertRaises(HandoffNeeded):
            # acapitani is not given and would be downloaded first, if the hand-off were not checked
            self.build(self.write_config(), {})
        self.assertEqual(list(self.downloads.iterdir()), [])

    def test_a_missing_roboflow_key_and_archive_says_what_is_needed(self) -> None:
        acapitani, _ = self.make_archives(roboflow_path=self.root / "somewhere-else.zip")
        with self.assertRaises(HandoffNeeded) as raised:
            self.build(self.write_config(), {"acapitani": acapitani})
        message = str(raised.exception)
        self.assertIn("ROBOFLOW_API_KEY", message)
        self.assertIn(str(self.downloads / "roboflow.zip"), message)
        self.assertIn("--roboflow-archive", message)
        self.assertIn("Nothing was written", message)
        self.assertFalse(self.out.exists())

    def test_an_api_key_is_used_to_export_and_download_the_archive(self) -> None:
        acapitani, dropped = self.make_archives(roboflow_path=self.root / "dropped.zip")
        with mock.patch.object(archives_module, "_roboflow_export_link",
                               return_value=dropped.as_uri()) as export:
            self.build(self.write_config(), {"acapitani": acapitani},
                       roboflow_api_key="a-key")
        self.assertEqual(export.call_args.args[1], "a-key")
        self.assertTrue((self.downloads / "roboflow.zip").exists())
        self.assertIn("roboflow-chess-pieces-IMG_A.jpg", self.images())


class TheApiKey(CorpusCase):
    def test_never_appears_in_a_refusal(self) -> None:
        acapitani, _ = self.make_archives(roboflow_path=self.root / "somewhere-else.zip")
        with mock.patch.object(archives_module.urllib.request, "urlopen",
                               side_effect=OSError("cannot reach https://api.example/x?api_key=a-key")):
            with self.assertRaises(CorpusError) as raised:
                self.build(self.write_config(), {"acapitani": acapitani},
                           roboflow_api_key="a-key")
        self.assertNotIn("a-key", str(raised.exception))
        self.assertIn("<redacted>", str(raised.exception))


class AFailedBuild(CorpusCase):
    def test_an_archive_that_is_not_the_pinned_file_is_refused(self) -> None:
        acapitani, roboflow = self.make_archives()
        sources = [support.acapitani_source(sha256="0" * 64), support.roboflow_source()]
        with self.assertRaises(CorpusError) as raised:
            self.build(self.write_config(sources=sources),
                       {"acapitani": acapitani, "roboflow-chess-pieces": roboflow})
        self.assertIn("0" * 64, str(raised.exception))
        self.assertIn("pins", str(raised.exception))
        self.assertFalse(self.out.exists())

    def test_a_source_class_the_config_does_not_map_writes_nothing(self) -> None:
        acapitani, _ = self.make_archives(
            roboflow_boxes={"IMG_A.jpg": [("dragon", [1, 2, 3, 4])]})
        self.out.mkdir(parents=True)
        marker = self.out / "an-earlier-corpus.txt"
        marker.write_text("still here")
        with self.assertRaises(CorpusError) as raised:
            self.build(self.write_config(), {"acapitani": acapitani,
                                             "roboflow-chess-pieces": self.downloads / "roboflow.zip"})
        self.assertIn("dragon", str(raised.exception))
        self.assertEqual(marker.read_text(), "still here")
        self.assertEqual([path.name for path in self.out.iterdir()], ["an-earlier-corpus.txt"])

    def test_a_corpus_with_no_validation_board_writes_nothing(self) -> None:
        config_path = self.write_config(sources=[support.acapitani_source()])
        config = load_config(config_path)
        train_group = next(f"G{index:03d}" for index in range(2000)
                           if split_for(config, f"acapitani/G{index:03d}") == "train")
        acapitani, _ = self.make_archives(
            acapitani_images={f"{train_group}_IMG001.jpg":
                              support.jpeg_bytes(100, 100, train_group)},
            acapitani_labels={f"{train_group}_IMG001": [(0, 0.5, 0.5, 0.2, 0.2)]})
        with self.assertRaises(CorpusError) as raised:
            self.build(config_path, {"acapitani": acapitani})
        self.assertIn("validation", str(raised.exception))
        self.assertFalse(self.out.exists())


class Duplicates(CorpusCase):
    def test_an_image_that_appears_in_both_sources_is_trained_on_once(self) -> None:
        shared = support.jpeg_bytes(120, 120)
        images = dict(self.acapitani_images)
        images["G011_IMG001.jpg"] = shared
        labels = dict(self.acapitani_labels)
        labels["G011_IMG001"] = [(0, 0.5, 0.5, 0.2, 0.2)]
        splits = {name: dict(files) for name, files in self.roboflow_splits.items()}
        splits["train"]["IMG_E.jpg"] = (shared, [])
        boxes = dict(self.roboflow_boxes)
        boxes["IMG_E.jpg"] = [("white-pawn", [10, 10, 20, 20])]
        acapitani, roboflow = self.make_archives(
            acapitani_images=images, acapitani_labels=labels,
            roboflow_splits=splits, roboflow_boxes=boxes)
        self.build(self.write_config(), {"acapitani": acapitani,
                                         "roboflow-chess-pieces": roboflow})
        self.assertIn("acapitani-G011_IMG001.jpg", self.images())
        self.assertNotIn("roboflow-chess-pieces-IMG_E.jpg", self.images())
        self.assertEqual(self.corpus()["excluded"]["duplicates"],
                         ["roboflow-chess-pieces-IMG_E.jpg"])


class TheCommandLine(CorpusCase):
    def run_cli(self, *arguments: str) -> subprocess.CompletedProcess:
        environment = {key: value for key, value in os.environ.items()
                       if key != "ROBOFLOW_API_KEY"}
        return subprocess.run([PYTHON, str(CLI), *arguments], capture_output=True, text=True,
                              env=environment, cwd=self.root)

    def test_builds_the_corpus_and_says_where_it_is(self) -> None:
        acapitani, roboflow = self.make_archives()
        elsewhere = self.root / "elsewhere"
        result = self.run_cli("--config", str(self.write_config()),
                              "--staging", str(self.staging),
                              "--repo-root", str(self.repo),
                              "--out", str(elsewhere),
                              "--acapitani-archive", str(acapitani),
                              "--roboflow-archive", str(roboflow))
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn(str(elsewhere), result.stdout)
        self.assertTrue((elsewhere / "train" / "_annotations.coco.json").is_file())
        self.assertFalse(self.out.exists())

    def test_a_missing_hand_off_is_exit_2_with_both_routes_named(self) -> None:
        acapitani, _ = self.make_archives(roboflow_path=self.root / "somewhere-else.zip")
        result = self.run_cli("--config", str(self.write_config()),
                              "--staging", str(self.staging),
                              "--repo-root", str(self.repo),
                              "--acapitani-archive", str(acapitani))
        self.assertEqual(result.returncode, 2)
        self.assertIn("ROBOFLOW_API_KEY", result.stderr)
        self.assertIn("--roboflow-archive", result.stderr)
        self.assertFalse(self.out.exists())


if __name__ == "__main__":
    unittest.main()
