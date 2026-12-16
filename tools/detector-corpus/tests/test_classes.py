"""The twelve classes: every source class finds a home, and a generic bishop is only guessed when
the photograph says which colour it is.

The rule is the Issue's: a source's plain "bishop" is remapped only where the colour is unambiguous,
and its samples are excluded otherwise. The tests state what makes a colour unambiguous — the other
pieces the source itself labelled in the same photograph — and what happens when nothing does.
"""
from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

import support
from detector_corpus import CorpusError, load_config
from detector_corpus.classes import map_classes
from detector_corpus.sources import Box, ScannedImage


def image(name: str, *classes: str) -> ScannedImage:
    return ScannedImage(
        name=name, member=f"train/{name}", width=100, height=100,
        boxes=tuple(Box(source_class=source_class, bbox=(1.0, 2.0, 3.0, 4.0))
                    for source_class in classes))


class SourceCase(unittest.TestCase):
    def setUp(self) -> None:
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        config = load_config(support.write_json(
            Path(self.directory.name) / "config.json", support.corpus_config()))
        self.source = config.sources[1]


class TheTwelve(SourceCase):
    def test_a_twelve_class_source_is_remapped_one_to_one(self) -> None:
        result = map_classes(self.source, [image("a.jpg", "white-queen", "black-rook")])
        self.assertEqual([box.category for box in result.images[0].boxes],
                         ["white-queen", "black-rook"])

    def test_a_class_the_source_annotated_but_the_config_does_not_map_is_refused(self) -> None:
        with self.assertRaises(CorpusError) as raised:
            map_classes(self.source, [image("a.jpg", "white-pawn", "dragon")])
        self.assertIn("dragon", str(raised.exception))
        self.assertIn(self.source.id, str(raised.exception))

    def test_an_unmapped_class_is_dropped_and_counted(self) -> None:
        result = map_classes(self.source, [image("a.jpg", "chess-pieces", "white-pawn")])
        self.assertEqual([box.category for box in result.images[0].boxes], ["white-pawn"])
        self.assertEqual(result.dropped, {"chess-pieces": 1})


class AGenericBishop(SourceCase):
    def test_is_white_when_the_photographs_other_pieces_are_white(self) -> None:
        result = map_classes(self.source, [image("a.jpg", "bishop", "white-king", "white-pawn")])
        self.assertEqual([box.category for box in result.images[0].boxes],
                         ["white-bishop", "white-king", "white-pawn"])

    def test_is_black_when_the_photographs_other_pieces_are_black(self) -> None:
        result = map_classes(self.source, [image("a.jpg", "black-rook", "bishop")])
        self.assertEqual([box.category for box in result.images[0].boxes],
                         ["black-rook", "black-bishop"])

    def test_excludes_the_photograph_when_both_colours_stand_on_it(self) -> None:
        result = map_classes(self.source, [image("a.jpg", "bishop", "white-king", "black-pawn")])
        self.assertEqual(result.images, [])
        self.assertEqual([excluded.name for excluded in result.ambiguous], ["a.jpg"])

    def test_excludes_the_photograph_when_nothing_else_says_which_colour(self) -> None:
        result = map_classes(self.source, [image("a.jpg", "bishop")])
        self.assertEqual(result.images, [])
        self.assertEqual([excluded.name for excluded in result.ambiguous], ["a.jpg"])

    def test_leaves_photographs_without_one_alone(self) -> None:
        result = map_classes(self.source, [image("a.jpg", "white-pawn"), image("b.jpg", "black-pawn")])
        self.assertEqual([image_.scanned.name for image_ in result.images], ["a.jpg", "b.jpg"])


if __name__ == "__main__":
    unittest.main()
