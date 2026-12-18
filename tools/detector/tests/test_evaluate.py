"""The evaluation: decode, placement, scoring and the fixture report's own columns.

The arithmetic here is the app's, mirrored on the evaluation side so an exported ONNX file can be
scored before it ships: outputs matched by name, per-class sigmoid, the background slot dropped, the
tuned floor applied, centre-format boxes in photo pixels, no NMS; then the Outline's homography, the
box's bottom-centre, the centre fallback at an edge, two boxes in one square leaving it Unclear.
Every test is driven from scripted tensors and boxes, with no model, no image and no GPU.
"""
from __future__ import annotations

import math
import tempfile
import unittest
from pathlib import Path

import support
from detector.errors import RecipeError
from detector.evaluate import (
    BAR_LINE,
    EMPTY_CONFIDENCE,
    TABLE_HEADER,
    Board,
    BoardScore,
    Box,
    Detection,
    Quad,
    OwnerStanding,
    decode_detections,
    fixture_boards,
    homography,
    load_coco_truth,
    owner_standing,
    place,
    render_report,
    replay,
    score_board,
    tune_detection_threshold,
)

#: A square Outline covering the whole 1000x1000 photo: each cell is 125 px.
WHOLE = Quad.of([(0.0, 0.0), (1.0, 0.0), (1.0, 1.0), (0.0, 1.0)])

WHITE_PAWN = 0
WHITE_KING = 5
BLACK_KING = 11
BACKGROUND = 12


def detection(row: int, col: int, slot: int, score: float = 0.9,
              size: int = 100, height: int = 100) -> Detection:
    """A detection standing on the board cell (row, col) of [WHOLE] on a 1000x1000 photo."""
    centre_x = (col + 0.5) * 125.0
    centre_y = (row + 0.5) * 125.0
    return Detection(
        box=Box(centre_x=centre_x, centre_y=centre_y, width=float(size), height=float(height)),
        slot=slot, score=score,
    )


def logit(probability: float) -> float:
    return math.log(probability / (1.0 - probability))


class DecodingTheGraphsAnswer(unittest.TestCase):
    def test_the_two_answers_are_found_by_name_not_by_shape(self) -> None:
        boxes = [[0.5, 0.5, 0.2, 0.1]]
        rows = [[-8.0] * 13]
        rows[0][WHITE_PAWN] = 0.0  # sigmoid 0.5

        by_name = decode_detections(support.scripted_outputs(boxes, rows), 1000.0, 500.0, 0.4)
        swapped = decode_detections({"labels": [rows], "dets": [boxes]}, 1000.0, 500.0, 0.4)

        self.assertEqual(by_name, swapped)
        self.assertEqual(1, len(by_name))
        self.assertEqual("white-pawn", by_name[0].piece)
        self.assertAlmostEqual(0.5, by_name[0].score, places=5)

    def test_a_normalised_centre_format_box_becomes_the_photos_pixels(self) -> None:
        boxes = [[0.5, 0.5, 0.2, 0.1]]
        rows = [[0.0] * 13]
        rows[0][WHITE_PAWN] = logit(0.9)

        one = decode_detections(support.scripted_outputs(boxes, rows), 1000.0, 500.0, 0.4)[0]

        self.assertEqual(Box(centre_x=500.0, centre_y=250.0, width=200.0, height=50.0), one.box)
        self.assertEqual((500.0, 275.0), one.box.bottom_centre)
        self.assertEqual((400.0, 225.0), one.box.corners[0])

    def test_every_class_is_its_own_sigmoid_and_the_background_slot_is_never_a_piece(self) -> None:
        rows = [[-8.0] * 13]
        rows[0][WHITE_PAWN] = 0.0
        rows[0][BACKGROUND] = 5.0

        detections = decode_detections(
            support.scripted_outputs([[0.5, 0.5, 0.1, 0.1]], rows), 100.0, 100.0, 0.4)

        self.assertEqual(1, len(detections))
        self.assertEqual("white-pawn", detections[0].piece)
        self.assertAlmostEqual(0.5, detections[0].score, places=5)

    def test_one_query_that_clears_the_floor_on_two_classes_keeps_both(self) -> None:
        rows = [[-8.0] * 13]
        rows[0][WHITE_PAWN] = 2.0
        rows[0][WHITE_KING] = 1.0

        detections = decode_detections(
            support.scripted_outputs([[0.5, 0.5, 0.1, 0.1]], rows), 100.0, 100.0, 0.4)

        self.assertEqual({"white-pawn", "white-king"}, {d.piece for d in detections})

    def test_a_detection_at_or_below_the_tuned_floor_is_dropped(self) -> None:
        rows = [[-8.0] * 13]
        rows[0][WHITE_PAWN] = 0.0  # exactly 0.5

        self.assertEqual(
            [], decode_detections(support.scripted_outputs([[0.5, 0.5, 0.1, 0.1]], rows),
                                  100.0, 100.0, 0.5))
        self.assertEqual(
            1, len(decode_detections(support.scripted_outputs([[0.5, 0.5, 0.1, 0.1]], rows),
                                     100.0, 100.0, 0.49)))

    def test_overlapping_boxes_are_both_kept_because_the_decode_does_nms(self) -> None:
        rows = [[-8.0] * 13, [-8.0] * 13]
        rows[0][WHITE_PAWN] = 2.0
        rows[1][WHITE_PAWN] = 1.0

        detections = decode_detections(
            support.scripted_outputs([[0.5, 0.5, 0.2, 0.2], [0.51, 0.5, 0.2, 0.2]], rows),
            100.0, 100.0, 0.4)

        self.assertEqual(2, len(detections))
        self.assertGreater(detections[0].score, detections[1].score, "the surest first")

    def test_a_query_scoring_another_number_of_slots_is_refused(self) -> None:
        with self.assertRaises(RecipeError) as raised:
            decode_detections(support.scripted_outputs([[0.5, 0.5, 0.1, 0.1]], [[0.0] * 12]),
                              100.0, 100.0, 0.1)
        self.assertIn("13", str(raised.exception))

    def test_a_missing_answer_is_refused_by_name(self) -> None:
        with self.assertRaises(RecipeError) as raised:
            decode_detections({"dets": [[[0.5, 0.5, 0.1, 0.1]]]}, 100.0, 100.0, 0.1)
        self.assertIn("labels", str(raised.exception))

    def test_a_batch_of_another_size_is_refused(self) -> None:
        outputs = {
            "dets": [[[0.5, 0.5, 0.1, 0.1]], [[0.5, 0.5, 0.1, 0.1]]],
            "labels": [[[-8.0] * 13], [[-8.0] * 13]],
        }
        with self.assertRaises(RecipeError) as raised:
            decode_detections(outputs, 100.0, 100.0, 0.1)
        self.assertIn("2 photos", str(raised.exception))

    def test_an_empty_answer_decodes_to_no_detections(self) -> None:
        self.assertEqual([], decode_detections(support.scripted_outputs([], []), 100.0, 100.0, 0.1))


class Placement(unittest.TestCase):
    def test_the_homography_maps_the_outline_corners_to_the_boards_corners(self) -> None:
        source = [(100.0, 50.0), (900.0, 50.0), (900.0, 850.0), (100.0, 850.0)]
        destination = [(0.0, 0.0), (8.0, 0.0), (8.0, 8.0), (0.0, 8.0)]

        transform = homography(source, destination)

        for (x, y), (u, v) in zip(source, destination):
            a, b, c, d, e, f, g, h, i = transform
            w = g * x + h * y + i
            self.assertAlmostEqual(u, (a * x + b * y + c) / w, places=6)
            self.assertAlmostEqual(v, (d * x + e * y + f) / w, places=6)

    def test_a_box_wholly_inside_a_square_lands_on_that_square(self) -> None:
        placed = place([detection(row=0, col=0, slot=WHITE_PAWN)], WHOLE, 1000, 1000)

        self.assertEqual("white-pawn", placed[(0, 0)].piece)
        self.assertAlmostEqual(0.9, placed[(0, 0)].confidence, places=5)
        self.assertIsNone(placed[(1, 1)].piece)

    def test_a_tall_box_stands_on_the_square_its_base_is_in(self) -> None:
        # A 250 px tall box centred on the row-1 cell, col 0: its body leans over rows 1 and 2, and
        # its base (y = 375 px = 3 squares down) stands on row 3.
        tall = Detection(
            box=Box(centre_x=62.5, centre_y=250.0, width=100.0, height=250.0),
            slot=BLACK_KING, score=0.9,
        )

        placed = place([tall], WHOLE, 1000, 1000)

        self.assertEqual("black-king", placed[(3, 0)].piece)
        self.assertIsNone(placed[(1, 0)].piece, "the square its body leans over stays empty")
        self.assertIsNone(placed[(2, 0)].piece)

    def test_an_edge_box_whose_base_leaves_the_board_uses_its_centre(self) -> None:
        # A box standing on the bottom edge of the whole-photo outline: its base is off the board.
        edge = Detection(
            box=Box(centre_x=62.5, centre_y=990.0, width=100.0, height=120.0),
            slot=WHITE_KING, score=0.8,
        )

        placed = place([edge], WHOLE, 1000, 1000)

        self.assertEqual("white-king", placed[(7, 0)].piece)
        self.assertAlmostEqual(0.8, placed[(7, 0)].confidence, places=5)

    def test_two_boxes_in_one_square_keep_the_higher_score_and_leave_it_unclear(self) -> None:
        sure = detection(row=4, col=4, slot=WHITE_PAWN, score=0.9)
        unsure = detection(row=4, col=4, slot=WHITE_KING, score=0.6)

        placed = place([sure, unsure], WHOLE, 1000, 1000)

        self.assertEqual("white-pawn", placed[(4, 4)].piece)
        self.assertAlmostEqual(0.9 * 0.25, placed[(4, 4)].confidence, places=5)
        self.assertLess(placed[(4, 4)].confidence, 0.5, "a contested square is Unclear")

    def test_two_boxes_in_one_square_are_contested_whichever_order_they_arrive_in(self) -> None:
        sure = detection(row=4, col=4, slot=WHITE_PAWN, score=0.9)
        unsure = detection(row=4, col=4, slot=WHITE_KING, score=0.6)

        forward = place([sure, unsure], WHOLE, 1000, 1000)
        backward = place([unsure, sure], WHOLE, 1000, 1000)

        self.assertEqual(forward, backward)

    def test_a_box_wholly_outside_the_outline_is_ignored(self) -> None:
        inside = Quad.of([(0.5, 0.5), (1.0, 0.5), (1.0, 1.0), (0.5, 1.0)])
        # A box in the top-left quarter of the photo, well outside that outline.
        outside = Detection(
            box=Box(centre_x=125.0, centre_y=125.0, width=100.0, height=100.0),
            slot=WHITE_PAWN, score=0.9,
        )

        placed = place([outside], inside, 1000, 1000)

        self.assertTrue(all(square.piece is None for square in placed.values()))

    def test_an_empty_board_is_64_empty_squares_read_with_certainty(self) -> None:
        placed = place([], WHOLE, 1000, 1000)

        self.assertEqual(64, len(placed))
        self.assertTrue(all(square.piece is None for square in placed.values()))
        self.assertTrue(all(square.confidence == EMPTY_CONFIDENCE for square in placed.values()))

    def test_a_piece_square_below_half_is_unclear_and_one_at_half_is_not(self) -> None:
        low = detection(row=0, col=0, slot=WHITE_PAWN, score=0.4)
        at_half = detection(row=1, col=0, slot=WHITE_PAWN, score=0.5)

        placed = place([low, at_half], WHOLE, 1000, 1000)

        self.assertLess(placed[(0, 0)].confidence, 0.5)
        self.assertGreaterEqual(placed[(1, 0)].confidence, 0.5)


def empty_board(name: str = "board.jpg", kind: str = "photograph", board_set: str = "spike") -> Board:
    return Board(
        board=name, kind=kind, set=board_set, photo=Path("unused.jpg"), outline=WHOLE,
        expected={(row, col): None for row in range(8) for col in range(8)},
    )


class ScoringInTheReportsColumns(unittest.TestCase):
    def test_a_board_is_scored_by_the_squares_it_read(self) -> None:
        board = empty_board()
        placed = place([
            detection(row=0, col=0, slot=WHITE_PAWN, score=0.9),
            detection(row=7, col=7, slot=BLACK_KING, score=0.9),
        ], WHOLE, 1000, 1000)

        score = score_board(board, placed, millis=123)

        self.assertEqual(62, score.squares_right)
        self.assertEqual(2, score.wrong_squares)
        self.assertFalse(score.exactly_right)
        self.assertEqual(62, score.empty_right)
        self.assertEqual(64, score.empty_total)
        self.assertEqual(0, score.pieces_total)
        self.assertEqual(123, score.millis)

    def test_a_board_read_exactly_is_exactly_right(self) -> None:
        board = empty_board()
        placed = place([], WHOLE, 1000, 1000)

        score = score_board(board, placed, millis=100)

        self.assertEqual(64, score.squares_right)
        self.assertEqual(0, score.wrong_squares)
        self.assertTrue(score.exactly_right)
        self.assertEqual(0, score.unclear)

    def test_a_scripted_detector_is_replayed_through_the_same_columns(self) -> None:
        first = empty_board("a.jpg")
        second = empty_board("b.jpg")

        scores = replay(
            [first, second],
            read=lambda board: (
                [detection(row=0, col=0, slot=WHITE_PAWN, score=0.9)]
                if board.board == "a.jpg" else [],
                (1000, 1000),
            ),
        )

        self.assertEqual([63, 64], [score.squares_right for score in scores])
        self.assertEqual([board.board for board in (first, second)],
                         [score.board for score in scores])

    def test_a_row_states_every_column_the_app_states(self) -> None:
        score = BoardScore(
            board="digital-board.jpg", kind="digital board", set="drawn",
            squares_right=60, pieces_right=30, pieces_total=32, empty_right=30, empty_total=32,
            unclear=2, millis=50,
        )

        report = render_report([score])

        self.assertIn(TABLE_HEADER, report)
        self.assertIn(
            "| digital-board.jpg | digital board | 60/64 (93.8%) | 30/32 (93.8%) | 30/32 (93.8%) | "
            "2 | 4 | no | 50 ms |",
            report,
        )
        self.assertIn("| digital board | 1 |", report)
        self.assertIn("| all boards | 1 |", report)

    def test_the_report_states_the_worst_board_and_the_owners_bar_as_reported_lines(self) -> None:
        worst = BoardScore(
            board="worst-photo.jpg", kind="photograph", set="spike",
            squares_right=60, pieces_right=28, pieces_total=32, empty_right=32, empty_total=32,
            unclear=5, millis=200,
        )
        good = BoardScore(
            board="good-photo.jpg", kind="photograph", set="spike",
            squares_right=64, pieces_right=32, pieces_total=32, empty_right=32, empty_total=32,
            unclear=0, millis=100,
        )

        report = render_report([worst, good])

        self.assertIn("**Worst board:** `worst-photo.jpg` — 4 wrong squares.", report)
        self.assertIn(BAR_LINE, report)
        self.assertIn("Photographs:", report)
        self.assertIn("below the bar", report)
        self.assertIn("Reported, never a build gate.", report)
        self.assertIn("| photograph | 2 |", report)

    def test_the_owner_set_has_a_section_of_its_own_with_the_bar_measured_on_it(self) -> None:
        owner_photo = BoardScore(
            board="owner-board-01", kind="photograph", set="owner",
            squares_right=63, pieces_right=31, pieces_total=32, empty_right=32, empty_total=32,
            unclear=1, millis=200,
        )
        spike = BoardScore(
            board="06-fianchetto.jpg", kind="photograph", set="spike",
            squares_right=50, pieces_right=22, pieces_total=32, empty_right=28, empty_total=32,
            unclear=16, millis=2000,
        )

        report = render_report([spike, owner_photo])

        self.assertIn("## The owner's set", report)
        owner_section = report.split("## The owner's set", 1)[1]
        self.assertIn("| owner-board-01 | photograph | 63/64 (98.4%) |", owner_section)
        self.assertNotIn("06-fianchetto.jpg", owner_section)
        self.assertIn(
            "**The owner's set:** 1 board; 63/64 (98.4%) squares right; their worst board has 1 wrong "
            "square — meets the bar.",
            owner_section,
        )

    def test_an_owner_set_below_the_bar_says_so(self) -> None:
        owner_photo = BoardScore(
            board="owner-board-01", kind="photograph", set="owner",
            squares_right=60, pieces_right=28, pieces_total=32, empty_right=32, empty_total=32,
            unclear=4, millis=200,
        )

        report = render_report([owner_photo])

        self.assertIn("4 wrong squares — below the bar.", report)

    def test_the_owner_set_states_the_standing_its_numbers_rest_on(self) -> None:
        owner_photo = BoardScore(
            board="owner-board-01", kind="photograph", set="owner",
            squares_right=63, pieces_right=31, pieces_total=32, empty_right=32, empty_total=32,
            unclear=1, millis=200,
        )

        report = render_report(
            [owner_photo],
            owner_standing=OwnerStanding(
                expected_fens=21, approved_by_owner=0,
                awaited=("the owner's approval of every expected FEN we label for them",),
            ),
        )

        owner_section = report.split("## The owner's set", 1)[1]
        self.assertIn("Expected FENs: 21, labelled by us; approved by the owner: 0.", owner_section)
        self.assertIn(
            "**Still awaited from the owner:** the owner's approval of every expected FEN we label "
            "for them.",
            owner_section,
        )

    def test_the_report_names_the_export_it_replayed(self) -> None:
        record = {
            "int8": {"file": "detector-small_int8.onnx", "sha256": "b" * 64},
            "score_floor": 0.35,
            "calibrated_on": [{"board": f"owner-board-{index:02d}", "sha256": "c" * 64}
                              for index in range(2, 22)],
        }

        score = BoardScore(
            board="01-top-view.jpg", kind="photograph", set="spike", squares_right=64,
            pieces_right=32, pieces_total=32, empty_right=32, empty_total=32, unclear=0, millis=100,
        )

        report = render_report([score], exported=record)

        self.assertIn("detector-small_int8.onnx", report)
        self.assertIn("b" * 64, report)
        self.assertIn("0.35", report)
        self.assertIn("20 held-out deployment-domain photographs", report)
        self.assertNotIn("Calibration and measurement overlap", report,
                         "nothing scored here is in the calibration set")

    def test_the_report_says_which_rows_are_in_sample_for_the_quantised_graph(self) -> None:
        record = {
            "int8": {"file": "detector-small_int8.onnx", "sha256": "b" * 64},
            "score_floor": 0.55,
            "calibrated_on": [{"board": "owner-board-02", "sha256": "c" * 64}],
        }
        spike = BoardScore(
            board="01-top-view.jpg", kind="photograph", set="spike", squares_right=64,
            pieces_right=32, pieces_total=32, empty_right=32, empty_total=32, unclear=0, millis=100,
        )
        owner = BoardScore(
            board="owner-board-02", kind="photograph", set="owner", squares_right=62,
            pieces_right=1, pieces_total=3, empty_right=61, empty_total=61, unclear=0, millis=100,
        )

        report = render_report([spike, owner], exported=record)

        self.assertIn("**Calibration and measurement overlap.**", report)
        self.assertIn("1 of the boards scored below are those photographs", report)
        self.assertIn("The 1 boards that are not", report)

    def test_the_owner_set_states_what_was_never_trained_or_tuned_on(self) -> None:
        owner_photo = BoardScore(
            board="owner-board-01", kind="photograph", set="owner", squares_right=64,
            pieces_right=32, pieces_total=32, empty_right=32, empty_total=32, unclear=0, millis=100,
        )

        report = render_report([owner_photo])

        owner_section = report.split("## The owner's set", 1)[1]
        self.assertIn("never trained on and whose score floor was never tuned on", owner_section)


class TheFixtureBoards(unittest.TestCase):
    def test_every_committed_fixture_board_is_read_with_its_outline_and_position(self) -> None:
        boards = fixture_boards(support.REPO)

        names = [board.board for board in boards]
        self.assertEqual(27, len(boards), names)
        self.assertIn("01-top-view.jpg", names)
        self.assertIn("owner-board-01", names)
        self.assertIn("owner-board-21", names)
        for board in boards:
            self.assertEqual(64, len(board.expected))
            self.assertIn(board.kind, ("photograph", "digital board"))
            self.assertIn(board.set, ("spike", "owner"))
            for x, y in board.outline.corners:
                self.assertTrue(0.0 <= x <= 1.0 and 0.0 <= y <= 1.0)

    def test_the_spike_boards_are_the_spikes_photographs_against_their_fens(self) -> None:
        boards = {board.board: board for board in fixture_boards(support.REPO)}

        top_view = boards["01-top-view.jpg"]
        self.assertEqual("spike", top_view.set)
        self.assertEqual("white-rook", top_view.expected[(7, 0)], "a1 is a white rook")
        self.assertEqual("black-rook", top_view.expected[(0, 0)], "a8 is a black rook")
        self.assertEqual(32, sum(1 for piece in top_view.expected.values() if piece is not None))

        empty = boards["02-perfil-view-5-empty.jpg"]
        self.assertTrue(all(piece is None for piece in empty.expected.values()))

    def test_a_white_at_top_board_is_expected_through_its_own_orientation(self) -> None:
        boards = {board.board: board for board in fixture_boards(support.REPO)}

        upside_down = boards["owner-board-03"]
        self.assertEqual("owner", upside_down.set)
        self.assertEqual("white-rook", upside_down.expected[(0, 0)],
                         "with White at the top the top-left cell is h1, a white rook")
        self.assertEqual("black-rook", upside_down.expected[(7, 7)])

    def test_the_owners_board_is_read_inside_the_outline_the_owner_set(self) -> None:
        boards = {board.board: board for board in fixture_boards(support.REPO)}

        owner_board = boards["owner-board-01"]
        self.assertEqual("owner", owner_board.set)
        self.assertEqual("photograph", owner_board.kind)
        self.assertTrue(owner_board.photo.is_file())

    def test_a_held_out_board_is_placed_through_the_grid_its_annotation_was_drawn_from(self) -> None:
        import json

        readings = json.loads(
            (support.REPO / "tools/detector-corpus/held-out-readings.json").read_text())
        reading = next(entry for entry in readings["boards"] if entry["id"] == "owner-board-03")
        board = {b.board: b for b in fixture_boards(support.REPO)}["owner-board-03"]

        quad = reading["quad"]
        self.assertEqual((quad["tl"][0], quad["tl"][1]), board.outline.corners[0])
        self.assertEqual((quad["br"][0], quad["br"][1]), board.outline.corners[2])
        self.assertNotEqual(
            (reading["recogniser"]["tl"][0], reading["recogniser"]["tl"][1]),
            board.outline.corners[0],
            "the axis-aligned recogniser rectangle is not the grid the annotation uses",
        )

    def test_the_owner_sets_standing_states_its_fens_approvals_and_what_is_awaited(self) -> None:
        standing = owner_standing(support.REPO)

        self.assertEqual(21, standing.expected_fens)
        self.assertEqual(0, standing.approved_by_owner)
        self.assertTrue(standing.awaited)

    def test_every_held_out_board_is_one_of_the_owners_and_carries_pieces(self) -> None:
        held_out = [b for b in fixture_boards(support.REPO)
                    if b.set == "owner" and b.board != "owner-board-01"]

        self.assertEqual(20, len(held_out))
        for board in held_out:
            self.assertTrue(board.photo.is_file(), board.board)
            self.assertGreater(sum(1 for p in board.expected.values() if p is not None), 0)


class TuningTheFloor(unittest.TestCase):
    def test_the_threshold_with_the_best_detection_f1_on_the_validation_split_is_chosen(self) -> None:
        truth = {"board.jpg": [(WHITE_PAWN, (0.0, 0.0, 100.0, 100.0))]}
        right = Detection(Box(50.0, 50.0, 100.0, 100.0), WHITE_PAWN, 0.9)
        wrong = Detection(Box(50.0, 50.0, 100.0, 100.0), WHITE_KING, 0.36)

        threshold = tune_detection_threshold(
            support.recipe(), truth, {"board.jpg": [right, wrong]})

        # A threshold keeps a detection only above it, so every threshold short of 0.4 keeps the
        # false positive and reads F1 0.67; 0.4 is the first that drops it and reads 1.0.
        self.assertEqual(0.4, threshold)

    def test_a_validation_split_with_no_true_positives_keeps_the_lowest_threshold(self) -> None:
        truth = {"board.jpg": [(WHITE_PAWN, (0.0, 0.0, 100.0, 100.0))]}

        threshold = tune_detection_threshold(
            support.recipe(), truth, {"board.jpg": [Detection(Box(50.0, 50.0, 100.0, 100.0),
                                                              BLACK_KING, 0.9)]})

        self.assertEqual(support.recipe().evaluation.thresholds[0], threshold)

    def test_coco_annotations_become_boxes_by_class_slot_and_image_file(self) -> None:
        with tempfile.TemporaryDirectory() as directory:
            path = support.write_json(Path(directory) / "_annotations.coco.json", {
                "categories": [{"id": 0, "name": "white-pawn"}, {"id": 1, "name": "white-knight"}],
                "images": [{"id": 1, "file_name": "G001_1.jpg", "width": 100, "height": 100}],
                "annotations": [{"id": 1, "image_id": 1, "category_id": 1,
                                 "bbox": [10.0, 20.0, 30.0, 40.0]}],
            })

            truth = load_coco_truth(path)

        self.assertEqual({"G001_1.jpg": [(1, (10.0, 20.0, 40.0, 60.0))]}, truth)


if __name__ == "__main__":
    unittest.main()
