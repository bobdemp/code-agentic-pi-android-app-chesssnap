"""The corpus config: the twelve classes, the augmentation, and the class maps.

The config is a record as much as an input: it is what says which source class becomes which of the
twelve, and what augmentation the training recipe applies. These tests hold it to both.
"""
from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

import support
from detector_corpus import ConfigError, load_config

COMMITTED = support.TOOL / "config.json"


class TheCommittedConfig(unittest.TestCase):
    def test_names_the_twelve_piece_classes_in_order(self) -> None:
        config = load_config(COMMITTED)
        self.assertEqual(
            config.classes,
            ("white-pawn", "white-knight", "white-bishop", "white-rook", "white-queen", "white-king",
             "black-pawn", "black-knight", "black-bishop", "black-rook", "black-queen",
             "black-king"))

    def test_records_the_seven_augmentations_as_config(self) -> None:
        config = load_config(COMMITTED)
        self.assertEqual(sorted(config.augmentation), sorted(support.AUGMENTATIONS))
        for name, entry in config.augmentation.items():
            with self.subTest(augmentation=name):
                self.assertTrue(entry["transform"])
                self.assertGreater(entry["params"]["p"], 0)

    def test_names_the_two_sources_and_their_licences(self) -> None:
        config = load_config(COMMITTED)
        self.assertEqual([source.id for source in config.sources],
                         ["acapitani", "roboflow-chess-pieces"])
        self.assertEqual(config.sources[0].licence, "MIT")
        self.assertEqual(config.sources[1].licence, "CC BY 4.0")


class ARefusedConfig(unittest.TestCase):
    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)

    def load(self, config: dict) -> None:
        path = support.write_json(self.root / "config.json", config)
        load_config(path)

    def refused(self, config: dict, mention: str) -> None:
        with self.assertRaises(ConfigError) as raised:
            self.load(config)
        self.assertIn(mention, str(raised.exception))

    def test_without_an_augmentation_is_refused(self) -> None:
        config = support.corpus_config()
        del config["augmentation"]["shadow"]
        self.refused(config, "shadow")

    def test_with_a_duplicated_class_is_refused(self) -> None:
        config = support.corpus_config()
        config["classes"][-1] = "white-pawn"
        self.refused(config, "white-pawn")

    def test_whose_source_class_is_not_one_of_the_twelve_is_refused(self) -> None:
        config = support.corpus_config()
        config["sources"][0]["classes"]["map"]["3"] = "grey-bishop"
        self.refused(config, "grey-bishop")

    def test_whose_generic_piece_has_no_two_colours_is_refused(self) -> None:
        config = support.corpus_config()
        config["sources"][1]["classes"]["map"]["bishop"] = {"infer_colour_of": "dragon"}
        self.refused(config, "dragon")

    def test_with_two_sources_of_one_id_is_refused(self) -> None:
        config = support.corpus_config()
        config["sources"][1]["id"] = config["sources"][0]["id"]
        self.refused(config, config["sources"][0]["id"])

    def test_with_an_unknown_source_format_is_refused(self) -> None:
        config = support.corpus_config()
        config["sources"][0]["format"] = "ultralytics-yolo"
        self.refused(config, "ultralytics-yolo")

    def test_whose_validation_fraction_is_not_a_fraction_is_refused(self) -> None:
        config = support.corpus_config()
        config["splits"]["valid_fraction"] = 1.5
        self.refused(config, "valid_fraction")

    def test_that_is_not_json_is_refused_with_the_path(self) -> None:
        path = self.root / "config.json"
        path.write_text("{not json")
        with self.assertRaises(ConfigError) as raised:
            load_config(path)
        self.assertIn(str(path), str(raised.exception))


if __name__ == "__main__":
    unittest.main()
