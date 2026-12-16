"""The held-out photographs' boxes: the square a piece stands on, mapped through the board's corners.

The annotation is derived, not drawn: the readings say which square holds which piece, and these
tests hold the geometry that turns a square into a box, the refusals that keep a reading honest, and
— once it exists — the committed annotation to the readings it claims to be.
"""
from __future__ import annotations

import json
import unittest

import support
from detector_corpus import CorpusError
from detector_corpus.annotation import readings_to_coco, square_box

CLASSES = tuple(support.PACKAGES)

#: A board photographed square-on, filling the middle half of a 1000x800 photo.
SQUARE_ON = {"tl": (0.25, 0.25), "tr": (0.75, 0.25), "br": (0.75, 0.75), "bl": (0.25, 0.75)}


def record(boards: list[dict]) -> dict:
    return {"boards": boards, "permission": {"recorded_in": "permission.md",
                                             "training": "measurement-only"}}


def board(board_id: str = "owner-board-02", width: int = 1000, height: int = 800) -> dict:
    return {"id": board_id, "file": f"my_example_pics/{board_id}.jpg",
            "pixels": {"width": width, "height": height}}


class SquareBoxes(unittest.TestCase):
    def test_the_corner_squares_are_the_corner_eighths(self) -> None:
        # a8 is the top-left eighth, h1 the bottom-right one, of a board filling the middle half.
        self.assertEqual([250.0, 200.0, 62.5, 50.0], square_box(SQUARE_ON, "a8", 1000, 800))
        self.assertEqual([687.5, 550.0, 62.5, 50.0], square_box(SQUARE_ON, "h1", 1000, 800))

    def test_every_square_is_a_distinct_box_inside_the_board(self) -> None:
        boxes = {square: square_box(SQUARE_ON, square, 1000, 800)
                 for square in (f"{file}{rank}" for file in "abcdefgh" for rank in range(1, 9))}

        self.assertEqual(64, len(boxes))
        self.assertEqual(64, len({tuple(box) for box in boxes.values()}))
        for square, (x, y, width, height) in boxes.items():
            with self.subTest(square=square):
                self.assertGreaterEqual(x, 249.9)
                self.assertGreaterEqual(y, 199.9)
                self.assertLessEqual(x + width, 750.1)
                self.assertLessEqual(y + height, 600.1)

    def test_a_skewed_board_puts_the_far_rank_closer_together(self) -> None:
        # The same board photographed at an angle: the far edge is shorter, so a8 is narrower than a1.
        skewed = {"tl": (0.35, 0.10), "tr": (0.65, 0.10), "br": (0.85, 0.90), "bl": (0.15, 0.90)}

        far = square_box(skewed, "a8", 1000, 800)[2]
        near = square_box(skewed, "a1", 1000, 800)[2]
        self.assertLess(far, near, "a projected board's far rank is narrower than its near rank")


class Readings(unittest.TestCase):
    def test_the_readings_become_a_coco_file_keyed_by_the_record(self) -> None:
        readings = {"boards": [{"id": "owner-board-02", "quad": _quad(SQUARE_ON),
                                "squares": {"a8": "black-rook", "e1": "white-king"}}]}

        coco = readings_to_coco(readings, record([board()]), CLASSES)

        self.assertEqual("my_example_pics/owner-board-02.jpg", coco["images"][0]["file_name"])
        self.assertEqual([entry["name"] for entry in coco["categories"]], list(CLASSES))
        self.assertEqual([9, 5], [annotation["category_id"] for annotation in coco["annotations"]],
                         "black-rook is the tenth class, white-king the sixth, as the corpus orders them")
        self.assertEqual(["a8", "e1"], [annotation["square"] for annotation in coco["annotations"]])

    def test_a_class_outside_the_twelve_is_refused(self) -> None:
        readings = {"boards": [{"id": "owner-board-02", "quad": _quad(SQUARE_ON),
                                "squares": {"a8": "bishop"}}]}

        with self.assertRaises(CorpusError) as raised:
            readings_to_coco(readings, record([board()]), CLASSES)
        self.assertIn("is not one of the twelve", str(raised.exception))

    def test_a_board_the_record_does_not_hold_out_is_refused(self) -> None:
        readings = {"boards": [{"id": "owner-board-99", "quad": _quad(SQUARE_ON),
                                "squares": {"a8": "black-rook"}}]}

        with self.assertRaises(CorpusError) as raised:
            readings_to_coco(readings, record([board()]), CLASSES)
        self.assertIn("does not hold out", str(raised.exception))

    def test_a_board_left_unread_is_refused(self) -> None:
        readings = {"boards": []}

        with self.assertRaises(CorpusError) as raised:
            readings_to_coco(readings, record([board()]), CLASSES)
        self.assertIn("unread", str(raised.exception))

    def test_a_corner_outside_the_photo_is_refused(self) -> None:
        quad = _quad(SQUARE_ON)
        quad["tl"] = [1.4, 0.2]
        readings = {"boards": [{"id": "owner-board-02", "quad": quad,
                                "squares": {"a8": "black-rook"}}]}

        with self.assertRaises(CorpusError) as raised:
            readings_to_coco(readings, record([board()]), CLASSES)
        self.assertIn("outside the photo", str(raised.exception))

    def test_the_committed_annotation_is_the_one_the_readings_make(self) -> None:
        readings_path = support.TOOL / "held-out-readings.json"
        annotation_path = support.TOOL / "held-out-annotations.json"
        if not annotation_path.is_file():
            self.skipTest("the annotation has not been read off the photographs yet")

        from detector_corpus import load_config
        from detector_corpus.annotation import load_readings

        config = load_config(support.TOOL / "config.json")
        readings = load_readings(readings_path)
        record = json.loads((support.TOOL.parents[1] / config.held_out.record).read_text())
        expected = readings_to_coco(readings, record, config.classes)

        self.assertEqual(expected, json.loads(annotation_path.read_text()),
                         "the committed annotation is not what the readings make")


def _quad(quad: dict) -> dict:
    return {key: list(point) for key, point in quad.items()}


if __name__ == "__main__":
    unittest.main()
