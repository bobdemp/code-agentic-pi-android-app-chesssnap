"""Replaying an exported detector through the fixture report's own columns.

The app reads a Scan with the detector and places each piece on the square its base stands on (#63).
This module does the same arithmetic on the evaluation side, so an exported ONNX file can be scored
before the app ships it (#68): the decode is the app's own — outputs found by name, per-class
sigmoid, the background slot dropped, the score floor applied, centre-format boxes in photo pixels,
no NMS — and the placement is the app's own — the Outline's homography, the box's bottom-centre, the
centre fallback at an edge, two boxes in one square leaving it Unclear.

What comes out is the fixture report's own table (`AccuracyReport.kt`): the same nine columns, in the
same order, with the same n/n (pct%) cells, the same summary and the same owner's bar as reported
lines. That is what makes a detector row comparable with the classifier rows it replaces.

The pure parts — [decode_detections], [place], [score_board], [render_report] — are tested from
scripted tensors and boxes without a model, an image or a GPU. [DetectorSession] is the one part that
needs onnxruntime and Pillow.
"""
from __future__ import annotations

import math
import time
from collections.abc import Callable, Iterable, Mapping, Sequence
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from .config import CLASSES, SLOT_COUNT, Recipe
from .errors import RecipeError
from .records import read_json_object

#: The detector's two answers, by the names RF-DETR's ONNX export gives them.
BOXES_OUTPUT = "dets"
LOGITS_OUTPUT = "labels"

#: The squares on a board, eight by eight.
CELLS = 8

#: The score a contested square keeps of its winner's score: a guess, never half a reading (#63).
CONTESTED_SHARE = 0.25

#: An empty square is read with certainty (#63).
EMPTY_CONFIDENCE = 1.0

#: A square read below this confidence is Unclear (#63).
UNCLEAR_BELOW = 0.5

#: The bar the owner was given (#42), reported and never a gate.
BAR_SQUARE_PERCENT = 94
BAR_WRONG_SQUARES = 2
BAR_LINE = (
    "**The owner's bar:** at least 94% of squares right and no more than two wrong squares on any "
    "one board."
)

TABLE_HEADER = (
    "| Board | Kind | Squares | Pieces | Empty | Unclear | Wrong squares | Exactly right | Read |"
)
TABLE_DIVIDER = "|---|---|---|---|---|---|---|---|---|"
SUMMARY_HEADER = "| Kind | Boards | Squares | Pieces | Empty | Median read | Worst board |"
SUMMARY_DIVIDER = "|---|---|---|---|---|---|---|"

KIND_PHOTOGRAPH = "photograph"
KIND_DIGITAL = "digital board"

SET_SPIKE = "spike"
SET_OWNER = "owner"


# ---------------------------------------------------------------------------------------------
# Detections: what the graph answered, decoded into the photo's own pixels.
# ---------------------------------------------------------------------------------------------


@dataclass(frozen=True)
class Box:
    """A detection's box in the photo's pixels: a centre and a size."""

    centre_x: float
    centre_y: float
    width: float
    height: float

    @property
    def centre(self) -> tuple[float, float]:
        return (self.centre_x, self.centre_y)

    @property
    def bottom_centre(self) -> tuple[float, float]:
        """The piece's base: the middle of the box's bottom edge."""
        return (self.centre_x, self.centre_y + self.height / 2.0)

    @property
    def corners(self) -> list[tuple[float, float]]:
        left = self.centre_x - self.width / 2.0
        right = self.centre_x + self.width / 2.0
        top = self.centre_y - self.height / 2.0
        bottom = self.centre_y + self.height / 2.0
        return [(left, top), (right, top), (right, bottom), (left, bottom)]


@dataclass(frozen=True)
class Detection:
    """One piece the detector found: its box, the class slot it names and its score."""

    box: Box
    slot: int
    score: float

    @property
    def piece(self) -> str:
        return CLASSES[self.slot]


def decode_detections(
    outputs: Mapping[str, Any],
    photo_width: float,
    photo_height: float,
    score_floor: float,
) -> list[Detection]:
    """[outputs] decoded into detections in the photo's pixels, the surest first.

    The two answers are matched by name, never by shape: a twelve-class graph answers thirteen logit
    slots a query and a box is four numbers, and "the output whose last dimension is four" cannot say
    which four is which in general. Each class is its own sigmoid; the background slot is dropped
    before any score is looked at; a score at or below [score_floor] is dropped; there is no NMS.
    """
    boxes = _answer(outputs, BOXES_OUTPUT)
    logits = _answer(outputs, LOGITS_OUTPUT)
    if len(boxes) != len(logits):
        raise RecipeError(
            f"the detector answered {len(boxes)} boxes and {len(logits)} class rows: they are one "
            f"query each")
    detections: list[Detection] = []
    for query, (box_row, logit_row) in enumerate(zip(boxes, logits)):
        if len(box_row) != 4:
            raise RecipeError(f"query {query}: a detector box is 4 numbers, was {len(box_row)}")
        if len(logit_row) != SLOT_COUNT:
            raise RecipeError(
                f"query {query}: a detector query scores {SLOT_COUNT} slots (the twelve pieces and "
                f"the background), was {len(logit_row)}")
        box = Box(
            centre_x=float(box_row[0]) * photo_width,
            centre_y=float(box_row[1]) * photo_height,
            width=float(box_row[2]) * photo_width,
            height=float(box_row[3]) * photo_height,
        )
        for slot in range(len(CLASSES)):
            score = _sigmoid(float(logit_row[slot]))
            if score <= score_floor:
                continue
            detections.append(Detection(box=box, slot=slot, score=score))
    detections.sort(key=lambda detection: detection.score, reverse=True)
    return detections


def _answer(outputs: Mapping[str, Any], name: str) -> Sequence[Sequence[float]]:
    if name not in outputs:
        known = ", ".join(sorted(outputs))
        raise RecipeError(f'the detector answered {known}, which has no "{name}"')
    value = outputs[name]
    try:
        batch = list(value)
    except TypeError as error:
        raise RecipeError(f'"{name}" is not a tensor: {error}') from error
    if len(batch) != 1:
        raise RecipeError(f'"{name}" answered {len(batch)} photos, not one')
    return batch[0]


def _sigmoid(logit: float) -> float:
    # The ±88 clamp is exp's overflow guard: exp(88) is still a finite float32, exp(-(-88)) is not.
    logit = max(-88.0, min(88.0, logit))
    return 1.0 / (1.0 + math.exp(-logit))


# ---------------------------------------------------------------------------------------------
# Placement: a box on the square of the Outline it stands on.
# ---------------------------------------------------------------------------------------------


@dataclass(frozen=True)
class Quad:
    """A board's four corners in photo fractions, clockwise from the top left."""

    corners: tuple[tuple[float, float], tuple[float, float], tuple[float, float],
                   tuple[float, float]]

    def __post_init__(self) -> None:
        for x, y in self.corners:
            if not (0.0 <= x <= 1.0 and 0.0 <= y <= 1.0):
                raise RecipeError(
                    f"an outline is stated in photo fractions, and ({x}, {y}) is outside the photo")

    @classmethod
    def of(cls, corners: Iterable[Sequence[float]]) -> "Quad":
        points = [(float(point[0]), float(point[1])) for point in corners]
        if len(points) != 4:
            raise RecipeError(f"an outline is four corners, was {len(points)}")
        return cls(corners=(points[0], points[1], points[2], points[3]))

    def pixels(self, width: int, height: int) -> list[tuple[float, float]]:
        return [(x * width, y * height) for x, y in self.corners]


@dataclass(frozen=True)
class Placed:
    """One square's reading: the piece a box put there, or none, and how sure the read is."""

    piece: str | None
    confidence: float


def place(detections: Sequence[Detection], outline: Quad, width: int, height: int
          ) -> dict[tuple[int, int], Placed]:
    """The 64 cells of [outline], from the [detections] in the photo's pixels.

    A piece stands on the square its box's base stands on; a base that lands outside the board (an
    edge piece's box can run off it) falls back to the box's centre; a box whose every corner is off
    the board is ignored; two boxes in one square leave the higher score there and make the square
    Unclear. A square no box landed on is empty, read with certainty.
    """
    transform = homography(outline.pixels(width, height), _BOARD_CORNERS)
    cells: dict[tuple[int, int], tuple[Detection, bool]] = {}
    for detection in detections:
        box = detection.box
        corners = [_project(point, transform) for point in box.corners]
        if not any(_on_board(point) for point in corners):
            continue
        base = _project(box.bottom_centre, transform)
        standing = base if _on_board(base) else _project(box.centre, transform)
        if not _on_board(standing):
            continue
        cell = (int(standing[1]), int(standing[0]))
        existing = cells.get(cell)
        if existing is None:
            cells[cell] = (detection, False)
        elif detection.score > existing[0].score:
            cells[cell] = (detection, True)
        else:
            cells[cell] = (existing[0], True)

    placed: dict[tuple[int, int], Placed] = {}
    for row in range(CELLS):
        for col in range(CELLS):
            entry = cells.get((row, col))
            if entry is None:
                placed[(row, col)] = Placed(piece=None, confidence=EMPTY_CONFIDENCE)
                continue
            detection, contested = entry
            confidence = detection.score * CONTESTED_SHARE if contested else detection.score
            placed[(row, col)] = Placed(piece=detection.piece, confidence=confidence)
    return placed


def _on_board(point: tuple[float, float]) -> bool:
    x, y = point
    return 0.0 <= x < CELLS and 0.0 <= y < CELLS


def homography(
    source: Sequence[tuple[float, float]],
    destination: Sequence[tuple[float, float]],
) -> tuple[float, ...]:
    """The 3x3 projective map taking [source]'s four points to [destination]'s, row-major.

    Solved from the eight linear equations a projective map states, so the evaluation needs no
    OpenCV: the arithmetic is the app's (`Imgproc.getPerspectiveTransform`), the units are the
    photo's pixels into the board's eight-by-eight coordinates. The solve is in double precision
    where the app's is float32, so a box whose base sits within a millionth of a cell edge can
    land one cell differently; nothing else about the placement differs.
    """
    if len(source) != 4 or len(destination) != 4:
        raise RecipeError("a homography maps four corners to four corners")
    rows: list[list[float]] = []
    for (x, y), (u, v) in zip(source, destination):
        rows.append([x, y, 1.0, 0.0, 0.0, 0.0, -u * x, -u * y, u])
        rows.append([0.0, 0.0, 0.0, x, y, 1.0, -v * x, -v * y, v])
    solution = _solve(rows)
    return (solution[0], solution[1], solution[2],
            solution[3], solution[4], solution[5],
            solution[6], solution[7], 1.0)


def _solve(rows: list[list[float]]) -> list[float]:
    """Gaussian elimination with partial pivoting over eight equations in eight unknowns."""
    size = 8
    for column in range(size):
        pivot = max(range(column, size), key=lambda row: abs(rows[row][column]))
        if abs(rows[pivot][column]) < 1e-12:
            raise RecipeError("the outline is degenerate: its four corners do not define a plane")
        rows[column], rows[pivot] = rows[pivot], rows[column]
        pivot_value = rows[column][column]
        for index in range(column, size + 1):
            rows[column][index] /= pivot_value
        for row in range(size):
            if row == column:
                continue
            factor = rows[row][column]
            if factor == 0.0:
                continue
            for index in range(column, size + 1):
                rows[row][index] -= factor * rows[column][index]
    return [rows[index][size] for index in range(size)]


def _project(point: tuple[float, float], transform: tuple[float, ...]) -> tuple[float, float]:
    x, y = point
    a, b, c, d, e, f, g, h, i = transform
    w = g * x + h * y + i
    if w == 0.0:
        return (float("inf"), float("inf"))
    return ((a * x + b * y + c) / w, (d * x + e * y + f) / w)


_BOARD_CORNERS = (
    (0.0, 0.0),
    (float(CELLS), 0.0),
    (float(CELLS), float(CELLS)),
    (0.0, float(CELLS)),
)


# ---------------------------------------------------------------------------------------------
# Scoring and the report: the fixture report's own columns.
# ---------------------------------------------------------------------------------------------


@dataclass(frozen=True)
class BoardScore:
    """One board's result, in the same columns `AccuracyReport.kt` scores today's classifiers by."""

    board: str
    kind: str
    set: str
    squares_right: int
    pieces_right: int
    pieces_total: int
    empty_right: int
    empty_total: int
    unclear: int
    millis: int

    @property
    def wrong_squares(self) -> int:
        return 64 - self.squares_right

    @property
    def exactly_right(self) -> bool:
        return self.wrong_squares == 0

    def row(self) -> dict[str, Any]:
        """This board as a run record's fixture row, keyed by the report's own column names."""
        return {
            "board": self.board,
            "kind": self.kind,
            "set": self.set,
            "squares_right": self.squares_right,
            "pieces_right": self.pieces_right,
            "pieces_total": self.pieces_total,
            "empty_right": self.empty_right,
            "empty_total": self.empty_total,
            "unclear": self.unclear,
            "wrong_squares": self.wrong_squares,
            "exactly_right": self.exactly_right,
            "millis": self.millis,
        }


@dataclass(frozen=True)
class Board:
    """A fixture board the evaluation replays: its photo, its Outline and the position it holds."""

    board: str
    kind: str
    set: str
    photo: Path
    outline: Quad
    expected: Mapping[tuple[int, int], str | None]


def score_board(board: Board, placed: Mapping[tuple[int, int], Placed], millis: int) -> BoardScore:
    """[board]'s 64 squares against what [placed] put on them."""
    squares_right = 0
    pieces_right = 0
    pieces_total = 0
    empty_right = 0
    empty_total = 0
    unclear = 0
    for cell in _all_cells():
        want = board.expected.get(cell)
        got = placed.get(cell, Placed(piece=None, confidence=EMPTY_CONFIDENCE))
        if want == got.piece:
            squares_right += 1
        if want is None:
            empty_total += 1
            if got.piece is None:
                empty_right += 1
        else:
            pieces_total += 1
            if want == got.piece:
                pieces_right += 1
        if got.confidence < UNCLEAR_BELOW:
            unclear += 1
    return BoardScore(
        board=board.board, kind=board.kind, set=board.set, squares_right=squares_right,
        pieces_right=pieces_right, pieces_total=pieces_total, empty_right=empty_right,
        empty_total=empty_total, unclear=unclear, millis=millis,
    )


def _all_cells() -> tuple[tuple[int, int], ...]:
    return tuple((row, col) for row in range(CELLS) for col in range(CELLS))


def replay(
    boards: Sequence[Board],
    read: Callable[[Board], tuple[list[Detection], tuple[int, int]]],
) -> list[BoardScore]:
    """Read every board through [read] and score it in the report's columns, timing each read."""
    scores = []
    for board in boards:
        started = time.perf_counter()
        detections, (width, height) = read(board)
        placed = place(detections, board.outline, width, height)
        millis = round((time.perf_counter() - started) * 1000)
        scores.append(score_board(board, placed, millis))
    return scores


def xyxy_of_box(box: Box) -> tuple[float, float, float, float]:
    """A centre-format box as (left, top, right, bottom), the form COCO annotations use."""
    return (
        box.centre_x - box.width / 2.0,
        box.centre_y - box.height / 2.0,
        box.centre_x + box.width / 2.0,
        box.centre_y + box.height / 2.0,
    )


def intersection_over_union(
    one: Sequence[float], other: Sequence[float],
) -> float:
    """The IoU of two (left, top, right, bottom) boxes."""
    left = max(one[0], other[0])
    top = max(one[1], other[1])
    right = min(one[2], other[2])
    bottom = min(one[3], other[3])
    if right <= left or bottom <= top:
        return 0.0
    overlap = (right - left) * (bottom - top)
    area_one = max(0.0, one[2] - one[0]) * max(0.0, one[3] - one[1])
    area_other = max(0.0, other[2] - other[0]) * max(0.0, other[3] - other[1])
    union = area_one + area_other - overlap
    return overlap / union if union > 0 else 0.0


def load_coco_truth(path: Path) -> dict[str, list[tuple[int, tuple[float, float, float, float]]]]:
    """The validation split's boxes by image file: (class slot, xyxy) pairs from a COCO export."""
    raw = read_json_object(path, "COCO annotation")
    images = {entry["id"]: entry["file_name"] for entry in raw.get("images", [])}
    categories = {entry["id"]: index for index, entry in enumerate(raw.get("categories", []))}
    truth: dict[str, list[tuple[int, tuple[float, float, float, float]]]] = {
        name: [] for name in images.values()
    }
    for annotation in raw.get("annotations", []):
        name = images.get(annotation.get("image_id"))
        slot = categories.get(annotation.get("category_id"))
        if name is None or slot is None:
            continue
        x, y, w, h = annotation["bbox"]
        truth[name].append((slot, (x, y, x + w, y + h)))
    return truth


def tune_detection_threshold(
    recipe: Recipe,
    truth_by_image: Mapping[str, Sequence[tuple[int, tuple[float, float, float, float]]]],
    detections_by_image: Mapping[str, Sequence[Detection]],
    iou_floor: float = 0.5,
) -> float:
    """The threshold from the recipe's grid with the best detection F1 on the validation split.

    A detection counts as right when it shares a class and an IoU of at least [iou_floor] with an
    unmatched box the image's annotation holds; matches are greedy, surest detection first. Ties go
    to the lower threshold, because a missing piece is the failure the detector exists to fix.
    """
    best_threshold = recipe.evaluation.thresholds[0]
    best_f1 = -1.0
    for threshold in recipe.evaluation.thresholds:
        true_positive = 0
        predicted = 0
        expected = 0
        for name, truths in truth_by_image.items():
            expected += len(truths)
            kept = [
                detection for detection in detections_by_image.get(name, [])
                if detection.score > threshold
            ]
            predicted += len(kept)
            unmatched = list(truths)
            for detection in sorted(kept, key=lambda one: one.score, reverse=True):
                box = xyxy_of_box(detection.box)
                best_index = -1
                best_iou = iou_floor
                for index, (slot, other) in enumerate(unmatched):
                    if slot != detection.slot:
                        continue
                    iou = intersection_over_union(box, other)
                    if iou >= best_iou:
                        best_index = index
                        best_iou = iou
                if best_index >= 0:
                    unmatched.pop(best_index)
                    true_positive += 1
        precision = true_positive / predicted if predicted else 0.0
        recall = true_positive / expected if expected else 0.0
        f1 = 2 * precision * recall / (precision + recall) if precision + recall else 0.0
        if f1 > best_f1:
            best_f1 = f1
            best_threshold = threshold
    return best_threshold


@dataclass(frozen=True)
class OwnerStanding:
    """What the owner's set rests on: its expected FENs, the owner's approvals and what is awaited.

    `AccuracyReport.kt` never reports an owner board without this standing beside it, so a number
    cannot be quoted without saying which FENs the owner has checked.
    """

    expected_fens: int
    approved_by_owner: int
    awaited: tuple[str, ...] = ()


def render_report(
    scores: Sequence[BoardScore],
    exported: Mapping[str, Any] | None = None,
    owner_standing: OwnerStanding | None = None,
) -> str:
    """The fixture report as Markdown, in `AccuracyReport.kt`'s own table and columns."""
    lines: list[str] = []
    lines.append("# Recogniser accuracy on the fixture boards — the whole-board detector")
    lines.append("")
    lines.append(
        "Every board is scored the way the app reads it: the detector sees the decoded photo, each "
        "detection is placed on the square its box's base stands on, and a square's Confidence is the "
        "detection's score (an empty square's is 1.0). The columns are `AccuracyReport.kt`'s own, so "
        "these rows are comparable with the rows the two classifiers it replaces are measured by. The "
        "owner's bar below is reported, never asserted as a build gate."
    )
    if exported is not None:
        calibrated = {entry.get("board") for entry in exported.get("calibrated_on", [])}
        in_sample = [score.board for score in scores if score.board in calibrated]
        lines.append("")
        lines.append(
            f"Exported graph: `{exported.get('int8', {}).get('file', 'n/a')}`, SHA-256 "
            f"`{exported.get('int8', {}).get('sha256', 'n/a')}`, score floor "
            f"{exported.get('score_floor', 'n/a')}, calibrated on "
            f"{len(exported.get('calibrated_on', []))} held-out deployment-domain photographs."
        )
        if in_sample:
            lines.append("")
            lines.append(
                f"**Calibration and measurement overlap.** The int8 activation ranges come from "
                f"those {len(calibrated)} photographs, and {len(in_sample)} of the boards scored "
                f"below are those photographs, so their rows are in-sample for the quantised graph. "
                f"The {len(scores) - len(in_sample)} boards that are not are the ones the graph was "
                f"never calibrated on."
            )
    lines.append("")
    lines.extend(_table(scores))
    lines.append("")
    lines.append("## Summary")
    lines.append("")
    lines.append(SUMMARY_HEADER)
    lines.append(SUMMARY_DIVIDER)
    for kind in _kinds(scores):
        rows = [score for score in scores if score.kind == kind]
        lines.append(_summary_row(kind, rows))
    lines.append(_summary_row("all boards", list(scores)))
    lines.append("")
    worst = _worst(scores)
    lines.append(
        f"**Worst board:** `{worst.board}` — {worst.wrong_squares} wrong squares."
        if worst is not None else "**Worst board:** no board was read."
    )
    lines.append("")
    lines.append(BAR_LINE)
    for kind in _kinds(scores):
        rows = [score for score in scores if score.kind == kind]
        lines.append(_standing_line(_plural_label(kind), rows))
    lines.append("Reported, never a build gate.")

    owner_rows = [score for score in scores if score.set == SET_OWNER]
    if owner_rows:
        lines.append("")
        lines.append("## The owner's set")
        lines.append("")
        lines.append(
            "The owner's own boards, scored by the same rules in the same columns as every other "
            "fixture, on photographs the detector never trained on and whose score floor was never "
            "tuned on (the floor is tuned on the corpus's validation split)."
        )
        if owner_standing is not None:
            lines.append(
                f"Expected FENs: {owner_standing.expected_fens}, labelled by us; approved by the "
                f"owner: {owner_standing.approved_by_owner}."
            )
            if owner_standing.awaited:
                lines.append(
                    "**Still awaited from the owner:** " + "; ".join(owner_standing.awaited) + "."
                )
        lines.append("")
        lines.extend(_table(owner_rows))
        lines.append("")
        owner_worst = _worst(owner_rows)
        if owner_worst is not None:
            lines.append(
                f"**Worst board:** `{owner_worst.board}` — {owner_worst.wrong_squares} wrong squares."
            )
            lines.append("")
        lines.append(BAR_LINE)
        lines.append(_standing_line("The owner's set", owner_rows))
        kinds = _kinds(owner_rows)
        if len(kinds) > 1:
            for kind in kinds:
                rows = [score for score in owner_rows if score.kind == kind]
                lines.append(_standing_line(f"The owner's set — {_plural_label(kind)}", rows))
        lines.append("Reported, never a build gate.")
    return "\n".join(lines) + "\n"


def _table(scores: Sequence[BoardScore]) -> list[str]:
    lines = [TABLE_HEADER, TABLE_DIVIDER]
    lines.extend(_table_row(score) for score in scores)
    return lines


def _table_row(score: BoardScore) -> str:
    return (
        f"| {score.board} | {score.kind} | "
        f"{_fraction(score.squares_right, 64)} | "
        f"{_fraction(score.pieces_right, score.pieces_total)} | "
        f"{_fraction(score.empty_right, score.empty_total)} | {score.unclear} | "
        f"{score.wrong_squares} | {_yes_no(score.exactly_right)} | {score.millis} ms |"
    )


def _summary_row(label: str, rows: Sequence[BoardScore]) -> str:
    squares_right = sum(row.squares_right for row in rows)
    pieces_right = sum(row.pieces_right for row in rows)
    pieces_total = sum(row.pieces_total for row in rows)
    empty_right = sum(row.empty_right for row in rows)
    empty_total = sum(row.empty_total for row in rows)
    worst = _worst(rows)
    worst_board = f"`{worst.board}` ({worst.wrong_squares} wrong)" if worst is not None else "none"
    return (
        f"| {label} | {len(rows)} | {_fraction(squares_right, 64 * len(rows))} | "
        f"{_fraction(pieces_right, pieces_total)} | {_fraction(empty_right, empty_total)} | "
        f"{_median_read(rows)} ms | {worst_board} |"
    )


def _standing_line(label: str, rows: Sequence[BoardScore]) -> str:
    squares_right = sum(row.squares_right for row in rows)
    total = 64 * len(rows)
    worst = _worst(rows)
    worst_wrong = worst.wrong_squares if worst is not None else 0
    meets = squares_right * 100 >= BAR_SQUARE_PERCENT * total and worst_wrong <= BAR_WRONG_SQUARES
    standing = "meets the bar" if meets else "below the bar"
    return (
        f"**{label}:** {len(rows)} {_plural(len(rows), 'board')}; "
        f"{_fraction(squares_right, total)} squares right; their worst board has {worst_wrong} wrong "
        f"{_plural(worst_wrong, 'square')} — {standing}."
    )


def _worst(rows: Sequence[BoardScore]) -> BoardScore | None:
    if not rows:
        return None
    return max(rows, key=lambda row: (row.wrong_squares, row.board))


def _kinds(rows: Sequence[BoardScore]) -> list[str]:
    ordered = []
    for kind in (KIND_PHOTOGRAPH, KIND_DIGITAL):
        if any(row.kind == kind for row in rows):
            ordered.append(kind)
    return ordered


def _plural_label(kind: str) -> str:
    label = "photographs" if kind == KIND_PHOTOGRAPH else "digital boards"
    return label[0].upper() + label[1:]


def _fraction(right: int, total: int) -> str:
    if total == 0:
        return f"{right}/{total} (n/a)"
    return f"{right}/{total} ({100.0 * right / total:.1f}%)"


def _median_read(rows: Sequence[BoardScore]) -> str:
    if not rows:
        return "n/a"
    values = sorted(row.millis for row in rows)
    middle = len(values) // 2
    median = float(values[middle]) if len(values) % 2 == 1 \
        else (values[middle - 1] + values[middle]) / 2.0
    if median.is_integer():
        return str(int(median))
    return f"{median:.1f}"


def _yes_no(value: bool) -> str:
    return "yes" if value else "no"


def _plural(count: int, noun: str) -> str:
    return noun if count == 1 else f"{noun}s"


# ---------------------------------------------------------------------------------------------
# The fixture boards: the spike's six, the owner's board and the twenty held out.
# ---------------------------------------------------------------------------------------------

#: Where the repository keeps the records the boards are read from.
SPIKE_MANIFEST = "tools/recogniser-spike/manifest.json"
SPIKE_PREDICTIONS = "tools/recogniser-spike/predictions.json"
OWNER_MANIFEST = "tools/owner-fixtures/manifest.json"
HELD_OUT_RECORD = "tools/owner-fixtures/held-out.json"
HELD_OUT_READINGS = "tools/detector-corpus/held-out-readings.json"
HELD_OUT_POSITIONS = "tools/detector-corpus/held-out-positions.txt"

#: The orientations the owner's positions record, and how a cell is named in each (Orientation.kt).
ORIENTATIONS = ("white-at-bottom", "white-at-top")


def fixture_boards(repo: Path) -> list[Board]:
    """Every board the evaluation scores: the spike's six, the owner's board, and the twenty held out."""
    repo = Path(repo)
    boards = [*_spike_boards(repo), *_owner_boards(repo), *_held_out_boards(repo)]
    if not boards:
        raise RecipeError(f"{repo}: no fixture board could be read")
    return boards


def owner_standing(repo: Path) -> OwnerStanding:
    """What the owner's set rests on, as the two records state it: FENs, approvals and what waits."""
    repo = Path(repo)
    manifest = read_json_object(repo / OWNER_MANIFEST, "owner manifest")
    record = read_json_object(repo / HELD_OUT_RECORD, "held-out record")
    fixtures = manifest.get("fixtures", [])
    boards = record.get("boards", [])
    approved = sum(
        1 for fixture in fixtures
        if isinstance(fixture.get("label"), Mapping)
        and fixture["label"].get("approved_by_owner") is True
    )
    # The manifest and the held-out draft state the same waits; each is named once, in order.
    awaited: list[str] = []
    for source in (manifest.get("still_awaited", []), record.get("still_awaited", [])):
        for line in source:
            line = str(line)
            if line not in awaited:
                awaited.append(line)
    return OwnerStanding(
        expected_fens=len(fixtures) + len(boards),
        approved_by_owner=approved,
        awaited=tuple(awaited),
    )


def _spike_boards(repo: Path) -> list[Board]:
    manifest = read_json_object(repo / SPIKE_MANIFEST, "spike manifest")
    predictions = read_json_object(repo / SPIKE_PREDICTIONS, "spike predictions")
    quads = {
        entry["file"]: entry["detected_quad"] for entry in predictions.get("fixtures", [])
    }
    boards = []
    for fixture in manifest.get("fixtures", []):
        path = fixture["file"]
        if path not in quads:
            raise RecipeError(
                f"{repo / SPIKE_PREDICTIONS}: no recorded outline for {path}; the evaluation places "
                f"detections through the Outline the Recogniser proposed")
        expected = _expected_from_fen(fixture["fen"], "white-at-bottom")
        boards.append(Board(
            board=Path(path).name, kind=KIND_PHOTOGRAPH, set=SET_SPIKE,
            photo=repo / "tools/recogniser-spike" / path,
            outline=Quad.of(quads[path]), expected=expected,
        ))
    return boards


def _owner_boards(repo: Path) -> list[Board]:
    manifest = read_json_object(repo / OWNER_MANIFEST, "owner manifest")
    orientation = str(manifest.get("orientation", "WHITE_AT_BOTTOM")).lower().replace("_", "-")
    if orientation not in ORIENTATIONS:
        raise RecipeError(f"{repo / OWNER_MANIFEST}: unknown orientation {orientation!r}")
    boards = []
    for fixture in manifest.get("fixtures", []):
        outline = fixture.get("outline")
        if not isinstance(outline, Mapping) or not isinstance(outline.get("corners"), Mapping):
            raise RecipeError(
                f"{repo / OWNER_MANIFEST}: {fixture.get('id')} carries no outline; the detector "
                f"evaluation places detections through the Outline the board is read inside")
        corners = outline["corners"]
        quad = Quad.of([
            (corners["top_left"]["x"], corners["top_left"]["y"]),
            (corners["top_right"]["x"], corners["top_right"]["y"]),
            (corners["bottom_right"]["x"], corners["bottom_right"]["y"]),
            (corners["bottom_left"]["x"], corners["bottom_left"]["y"]),
        ])
        kind = KIND_DIGITAL if fixture.get("kind") == "screenshot" else KIND_PHOTOGRAPH
        boards.append(Board(
            board=str(fixture["id"]), kind=kind, set=SET_OWNER, photo=repo / fixture["file"],
            outline=quad, expected=_expected_from_fen(fixture["fen"], orientation),
        ))
    return boards


def _held_out_boards(repo: Path) -> list[Board]:
    record = read_json_object(repo / HELD_OUT_RECORD, "held-out record")
    readings = {
        board["id"]: board for board in read_json_object(repo / HELD_OUT_READINGS, "held-out readings").get("boards", [])
    }
    positions = _held_out_positions(repo / HELD_OUT_POSITIONS)
    boards = []
    for entry in record.get("boards", []):
        board_id = str(entry["id"])
        reading = readings.get(board_id)
        position = positions.get(board_id)
        if reading is None:
            raise RecipeError(
                f"{repo / HELD_OUT_READINGS}: no reading for {board_id}; the evaluation needs the "
                f"board's outline and the piece on every square")
        if position is None:
            raise RecipeError(
                f"{repo / HELD_OUT_POSITIONS}: no position line for {board_id}")
        _, orientation, source = position
        # `quad` is the grid the board's annotation was drawn from: the playing surface's four
        # corners refined against the board's own square lines. `recogniser` is the axis-aligned
        # rectangle the Recogniser proposes today, which on a rotated board sits up to half a cell
        # off the squares (issue #72). The evaluation measures the detector, so it places through
        # the grid the expected position was made against.
        outline = reading["quad"]
        quad = Quad.of([
            (outline["tl"][0], outline["tl"][1]),
            (outline["tr"][0], outline["tr"][1]),
            (outline["br"][0], outline["br"][1]),
            (outline["bl"][0], outline["bl"][1]),
        ])
        # The position is what the board holds, in chess coordinates with a1 at White's left,
        # and its orientation says which side of the photo White is on. The reading's own square
        # names are the photo's cells read White at the bottom (a8 is the photo's top-left cell), so
        # the two are checked against each other: the annotation and the position cannot disagree.
        expected = _expected_from_position(source, orientation)
        read_cells = {cell: None for cell in _all_cells()}
        for square, piece in reading["squares"].items():
            if piece not in CLASSES:
                raise RecipeError(
                    f"{repo / HELD_OUT_READINGS}: {board_id} names {piece!r} on {square}, which is "
                    f"not one of the twelve")
            read_cells[_cell_of(square, "white-at-bottom")] = piece
        if read_cells != expected:
            disagree = [cell for cell in _all_cells() if read_cells[cell] != expected[cell]]
            row, col = disagree[0]
            raise RecipeError(
                f"{board_id}: the position {source!r} ({orientation}) and the reading disagree on "
                f"cell ({row}, {col}): the position holds {expected[(row, col)]!r}, the reading "
                f"{read_cells[(row, col)]!r}")
        boards.append(Board(
            board=board_id, kind=KIND_PHOTOGRAPH, set=SET_OWNER, photo=repo / entry["file"],
            outline=quad, expected=expected,
        ))
    return boards


def _held_out_positions(path: Path) -> dict[str, tuple[Path, str, str]]:
    """The position lines: board id -> (photo path, orientation, position), ignoring comments."""
    try:
        text = path.read_text()
    except OSError as error:
        raise RecipeError(f"{path}: cannot read the held-out positions: {error}") from error
    positions: dict[str, tuple[Path, str, str]] = {}
    for line in text.splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        parts = stripped.split(None, 3)
        if len(parts) < 4:
            raise RecipeError(
                f"{path}: a position line has an id, a photo, an orientation and a position: "
                f"{line!r}")
        board_id, photo, orientation, position = parts
        if orientation not in ORIENTATIONS:
            raise RecipeError(f"{path}: {board_id} states an unknown orientation: {orientation!r}")
        positions[board_id] = (Path(photo), orientation, position)
    return positions


def _expected_from_position(source: str, orientation: str) -> dict[tuple[int, int], str | None]:
    """A position as the piece (or None) on each of the 64 cells, read [orientation].

    [source] is either a FEN placement field (`rnbqkbnr/...`) or a piece list the position record
    also allows (`W: Pd5 Pe3 B: pb7`), in normal chess coordinates with a1 at White's left.
    """
    if "/" in source:
        return _expected_from_fen(source, orientation)
    return _expected_from_piece_list(source, orientation)


def _expected_from_piece_list(source: str, orientation: str) -> dict[tuple[int, int], str | None]:
    expected: dict[tuple[int, int], str | None] = {cell: None for cell in _all_cells()}
    colour = None
    for token in source.split():
        if token.endswith(":"):
            colour = {"W:": "white", "B:": "black"}.get(token)
            if colour is None:
                raise RecipeError(f"{source!r}: {token!r} names neither White nor Black")
            continue
        if colour is None or len(token) != 2:
            raise RecipeError(f"{source!r}: {token!r} is not a piece on a square")
        piece = _piece_of(token[0])
        if piece is None:
            raise RecipeError(f"{source!r}: {token!r} is not one of the twelve pieces")
        if token[0].isupper() != (colour == "white"):
            raise RecipeError(f"{source!r}: {token!r} does not match the colour {colour} it follows")
        expected[_cell_of(token[1:], orientation)] = piece
    return expected


def _expected_from_fen(fen: str, orientation: str) -> dict[tuple[int, int], str | None]:
    """A FEN placement field as the piece (or None) on each of the 64 cells."""
    placement = fen.split()[0]
    ranks = placement.split("/")
    if len(ranks) != 8:
        raise RecipeError(f"{fen!r} is not a position: {len(ranks)} ranks")
    expected: dict[tuple[int, int], str | None] = {cell: None for cell in _all_cells()}
    for index, rank_text in enumerate(ranks):
        rank = 7 - index
        file_index = 0
        for char in rank_text:
            if char.isdigit():
                file_index += int(char)
                continue
            piece = _piece_of(char)
            if piece is None:
                raise RecipeError(f"{fen!r} names a piece {char!r} that is not one of the twelve")
            expected[_cell_of(f"{'abcdefgh'[file_index]}{rank + 1}", orientation)] = piece
            file_index += 1
        if file_index != 8:
            raise RecipeError(f"{fen!r}: rank {index + 1} has {file_index} files")
    return expected


def _piece_of(char: str) -> str | None:
    kinds = {"p": "pawn", "n": "knight", "b": "bishop", "r": "rook", "q": "queen", "k": "king"}
    kind = kinds.get(char.lower())
    if kind is None:
        return None
    colour = "white" if char.isupper() else "black"
    return f"{colour}-{kind}"


def _cell_of(square: str, orientation: str) -> tuple[int, int]:
    """The cell the board names [square] at, read [orientation] (Orientation.squareAt, reversed)."""
    if len(square) != 2 or square[0] not in "abcdefgh" or square[1] not in "12345678":
        raise RecipeError(f"{square!r} is not a square")
    file_index = "abcdefgh".index(square[0])
    rank = int(square[1]) - 1
    if orientation == "white-at-bottom":
        return (7 - rank, file_index)
    if orientation == "white-at-top":
        return (rank, 7 - file_index)
    raise RecipeError(f"unknown orientation {orientation!r}")


# ---------------------------------------------------------------------------------------------
# The exported graph: preprocessing and one inference pass (onnxruntime + Pillow + numpy).
# ---------------------------------------------------------------------------------------------

#: ImageNet's per-channel mean and deviation, as `DetectorInput.kt` and the training pipeline state them.
IMAGENET_MEAN = (0.485, 0.456, 0.406)
IMAGENET_DEVIATION = (0.229, 0.224, 0.225)


class DetectorSession:
    """An exported ONNX detector, fed the tensor `DetectorInput.kt` feeds the app's graph.

    The photo is resized to the graph's own input with PIL's bilinear filter — stretched to the
    graph's shape, no letterboxing — scaled to [0, 1], normalised channel by channel with ImageNet's
    mean and deviation and laid out channels first. The detections come back in the original photo's
    pixels, through the same [decode_detections] the app's decoder mirrors. The app also bounds a
    Scan's long side at `Photos.MAX_SIDE` before this tensor is built; here the photo is read at
    its committed size, which is what the boxes are scaled back to, so scoring is unaffected.
    """

    def __init__(self, onnx_path: Path, score_floor: float) -> None:
        import onnxruntime as ort

        self.path = Path(onnx_path)
        self.score_floor = float(score_floor)
        self.session = ort.InferenceSession(str(self.path), providers=["CPUExecutionProvider"])
        inputs = self.session.get_inputs()
        if len(inputs) != 1:
            raise RecipeError(f"{self.path}: a detector graph has one input, has {len(inputs)}")
        self.input_name = inputs[0].name
        shape = inputs[0].shape
        if len(shape) != 4 or shape[1] != 3 or not shape[2] or not shape[3]:
            raise RecipeError(f"{self.path}: a detector input is one photo, NCHW, was {shape}")
        self.height = int(shape[2])
        self.width = int(shape[3])
        self.outputs = [output.name for output in self.session.get_outputs()]
        for name in (BOXES_OUTPUT, LOGITS_OUTPUT):
            if name not in self.outputs:
                raise RecipeError(
                    f"{self.path}: the graph answers {self.outputs}, which has no {name!r}")

    def detect(self, photo: Path) -> tuple[list[Detection], tuple[int, int]]:
        """Every piece the graph finds in [photo], and the photo's own size in pixels."""
        import numpy as np
        from PIL import Image

        with Image.open(photo) as image:
            rgb = image.convert("RGB")
            width, height = rgb.size
            resized = rgb.resize((self.width, self.height), Image.BILINEAR)
        pixels = np.asarray(resized, dtype=np.float32) / 255.0
        mean = np.asarray(IMAGENET_MEAN, dtype=np.float32)
        deviation = np.asarray(IMAGENET_DEVIATION, dtype=np.float32)
        normalised = (pixels - mean) / deviation
        tensor = normalised.transpose(2, 0, 1)[np.newaxis, ...].astype(np.float32)
        boxes, logits = self.session.run([BOXES_OUTPUT, LOGITS_OUTPUT], {self.input_name: tensor})
        detections = decode_detections(
            {BOXES_OUTPUT: boxes, LOGITS_OUTPUT: logits},
            float(width), float(height), self.score_floor,
        )
        return detections, (width, height)


def evaluate_boards(boards: Sequence[Board], detector: DetectorSession) -> list[BoardScore]:
    """Replay every board through [detector] and score it in the report's columns."""
    return replay(boards, lambda board: detector.detect(board.photo))
