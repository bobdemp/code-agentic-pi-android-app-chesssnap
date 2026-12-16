"""Splits grouped by board: no board in both a training and a measurement split.

A group is the unit the split is decided on — the board or the session a photograph belongs to —
and every photograph in a group goes to the same split. The decision is a stable hash of the seed
and the group, so a rebuild puts the same board in the same split, and adding a board does not move
the ones already there.
"""
from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

import support
from detector_corpus import load_config
from detector_corpus.splitting import group_key, split_for


class GroupKeys(unittest.TestCase):
    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.config = load_config(support.write_json(
            Path(self.directory.name) / "config.json", support.corpus_config()))
        self.acapitani, self.roboflow = self.config.sources

    def test_the_acapitani_board_is_the_leading_token_of_the_file_name(self) -> None:
        self.assertEqual(group_key(self.acapitani, "G033_IMG003.jpg"), "acapitani/G033")
        self.assertEqual(group_key(self.acapitani, "G033_IMG004.jpg"), "acapitani/G033")
        self.assertEqual(group_key(self.acapitani, "c691c519-alto_22.jpg"),
                         "acapitani/c691c519")
        self.assertNotEqual(group_key(self.acapitani, "G033_IMG003.jpg"),
                            group_key(self.acapitani, "G047_IMG003.jpg"))

    def test_a_photo_is_its_own_group_when_the_source_says_so(self) -> None:
        photo = support.acapitani_source(group={"by": "photo"})
        config = load_config(support.write_json(
            Path(self.directory.name) / "photo.json",
            support.corpus_config(sources=[photo, support.roboflow_source()])))
        self.assertEqual(group_key(config.sources[0], "G033_IMG003.jpg"),
                         "acapitani/G033_IMG003")
        self.assertNotEqual(group_key(config.sources[0], "G033_IMG003.jpg"),
                            group_key(config.sources[0], "G033_IMG004.jpg"))

    def test_the_whole_source_is_one_board_when_the_source_says_so(self) -> None:
        self.assertEqual(group_key(self.roboflow, "IMG_0001.jpg"),
                         group_key(self.roboflow, "IMG_0002.jpg"))


class TheSplit(unittest.TestCase):
    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.config = load_config(support.write_json(
            Path(self.directory.name) / "config.json", support.corpus_config()))

    def test_a_group_is_always_put_in_the_same_split(self) -> None:
        self.assertEqual(split_for(self.config, "acapitani/G033"),
                         split_for(self.config, "acapitani/G033"))

    def test_the_split_is_only_training_or_validation(self) -> None:
        self.assertEqual({split_for(self.config, f"acapitani/G{index:03d}")
                          for index in range(50)}, {"train", "valid"})

    def test_the_validation_share_is_the_configured_fraction(self) -> None:
        config = support.corpus_config()
        config["splits"] = {"valid_fraction": 0.15, "seed": "fractions"}
        fifteen = load_config(support.write_json(
            Path(self.directory.name) / "fifteen.json", config))
        splits = [split_for(fifteen, f"board-{index}") for index in range(2000)]
        share = splits.count("valid") / len(splits)
        self.assertGreater(share, 0.13)
        self.assertLess(share, 0.17)

    def test_the_seed_decides_which_split(self) -> None:
        config = support.corpus_config()
        config["splits"] = {"valid_fraction": 0.15, "seed": "another-seed"}
        reseeded = load_config(support.write_json(
            Path(self.directory.name) / "reseeded.json", config))
        moved = [index for index in range(200)
                 if split_for(self.config, f"board-{index}")
                 != split_for(reseeded, f"board-{index}")]
        self.assertTrue(moved)


if __name__ == "__main__":
    unittest.main()
