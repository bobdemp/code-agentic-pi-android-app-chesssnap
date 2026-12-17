"""The held-out photographs' boxes: the square a piece stands on, mapped through the board's corners.

The annotation is derived, not drawn: the readings say which square holds which piece, and these
tests hold the geometry that turns a square into a box, the refusals that keep a reading honest, the
committed annotation to the readings it claims to be, and the readings' corners to the boards they
were fitted on — the last of those by reading the photographs, which needs Pillow.
"""
from __future__ import annotations

import json
import unittest
from functools import partial

import support
from detector_corpus import CorpusError, grid
from detector_corpus.annotation import readings_to_coco, square_box

#: Pillow is a generation-time tool here, as it is for the board art: a checkout need not have it,
#: and only the test that reads a photograph needs it.
try:
    from PIL import Image

    from detector_corpus.photos import PhotoView

    HAVE_PILLOW = True
except ImportError:
    HAVE_PILLOW = False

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

    def test_a_turned_board_is_boxed_by_all_four_of_a_squares_corners(self) -> None:
        # The grid follows the board's own square lines, so on a photograph taken at an angle a
        # square is a quadrilateral, not an upright rectangle: its box has to hold all four corners
        # or the piece on it falls out of its own box.
        turned = {"tl": (0.30, 0.20), "tr": (0.78, 0.34), "br": (0.66, 0.88), "bl": (0.16, 0.72)}
        homography = grid.coefficients([turned[key] for key in grid.CORNERS])

        for square, (file_index, rank_index) in (("a8", (0, 7)), ("d5", (3, 4)), ("h1", (7, 0))):
            with self.subTest(square=square):
                x, y, width, height = square_box(turned, square, 1000, 800)
                corners = [grid.project(homography, u, v)
                           for u in (file_index / 8, (file_index + 1) / 8)
                           for v in (1 - (rank_index + 1) / 8, 1 - rank_index / 8)]
                for corner_x, corner_y in corners:
                    self.assertGreaterEqual(round(corner_x * 1000, 2), x - 0.01)
                    self.assertLessEqual(round(corner_x * 1000, 2), x + width + 0.01)
                    self.assertGreaterEqual(round(corner_y * 800, 2), y - 0.01)
                    self.assertLessEqual(round(corner_y * 800, 2), y + height + 0.01)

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
        self.assertTrue(annotation_path.is_file(),
                        "the twenty held-out photographs carry no annotation to stage")

        from detector_corpus import load_config
        from detector_corpus.annotation import load_readings

        config = load_config(support.TOOL / "config.json")
        readings = load_readings(readings_path)
        record = json.loads((support.TOOL.parents[1] / config.held_out.record).read_text())
        expected = readings_to_coco(readings, record, config.classes)

        self.assertEqual(expected, json.loads(annotation_path.read_text()),
                         "the committed annotation is not what the readings make")


class CommittedGrids(unittest.TestCase):
    """The corners the boxes are mapped through follow the squares, not the surround."""

    def readings(self) -> dict:
        readings = json.loads((support.TOOL / "held-out-readings.json").read_text())
        return {board["id"]: board for board in readings["boards"]}

    def test_every_board_records_the_grid_its_boxes_come_from(self) -> None:
        for board_id, board in self.readings().items():
            with self.subTest(board=board_id):
                for key in ("quad", "recogniser", "grid", "squares"):
                    self.assertIn(key, board, f"{board_id} records no {key}")
                self.assertLessEqual(board["grid"]["worst_boundary"], grid.ALIGNED_TOLERANCE,
                                     f"{board_id}: a boundary sits off the grid")
                self.assertGreaterEqual(board["grid"]["correlation"],
                                        grid.CHECKERBOARD_FLOOR,
                                        f"{board_id}: the grid reads as no checkerboard")
                self.assertGreaterEqual(
                    board["grid"]["correlation"],
                    board["grid"]["correlation_before_fitting"],
                    f"{board_id}: the fit left the grid worse than the outline it replaced")

    @unittest.skipUnless(HAVE_PILLOW, "Pillow is needed to read a photograph")
    def test_a_committed_grid_is_where_the_board_squares_put_it(self) -> None:
        # A grid that follows the squares is where the fitting settles: run it again from the
        # committed corners and it must ask for no correction. Two boards — the steepest
        # photograph and a rotated one — rather than twenty, which is a tool's job (fit_held_out.py
        # --check) rather than a unit test's.
        from detector_corpus import grid, load_config

        config = load_config(support.TOOL / "config.json")
        record = json.loads((support.TOOL.parents[1] / config.held_out.record).read_text())
        photographs = {board["id"]: board for board in record["boards"]}
        readings = self.readings()
        for board_id in ("owner-board-04", "owner-board-19"):
            with self.subTest(board=board_id):
                board = photographs[board_id]
                with Image.open(support.TOOL.parents[1] / board["file"]) as opened:
                    image = opened.convert("RGB")
                corners = grid.quad_from_record(readings[board_id]["quad"], board_id)
                settled = grid.fit(corners, partial(PhotoView, image))

                self.assertLessEqual(
                    settled.correlation, grid.correlation(PhotoView(image, corners)) + 1e-3,
                    f"{board_id}: the board's own lines move the committed grid")
                self.assertLessEqual(settled.worst_boundary, grid.ALIGNED_TOLERANCE,
                                     f"{board_id}: a boundary the photograph settles sits off the "
                                     "committed grid")


def _quad(quad: dict) -> dict:
    return {key: list(point) for key, point in quad.items()}


if __name__ == "__main__":
    unittest.main()
