"""The held-out photographs' twelve-class boxes, from what a labeller read off each photo.

Issue #65 asks for a box for every piece on the owner's twenty boards. The boxes are not drawn by
hand: each is the square the piece stands on, mapped through the playing surface's four corners, so
the annotation says *which square holds which piece* — the question the owner's bar asks — and the
same photograph read twice gives the same boxes.

The readings are committed beside this tooling: per board, the four corners of the playing surface
as fractions of the photo, and the piece on every square that holds one. This module turns them into
a COCO file keyed by the record's own file names, and `held-out-annotations.json` is what it makes.
A test regenerates the file from the readings, so the committed annotation cannot drift from the
readings it claims to be.
"""
from __future__ import annotations

import json
from pathlib import Path

from .errors import CorpusError

#: The eight files and eight ranks, as a labeller writes a square.
FILES = "abcdefgh"


def load_readings(path: Path) -> dict:
    """The committed readings, refused when a board, a square or a class is not one of ours."""
    try:
        readings = json.loads(Path(path).read_text())
    except OSError as error:
        raise CorpusError(f"{path}: cannot read the readings: {error}") from error
    except json.JSONDecodeError as error:
        raise CorpusError(f"{path}: the readings are not JSON: {error}") from error
    if not isinstance(readings, dict) or not isinstance(readings.get("boards"), list):
        raise CorpusError(f"{path}: the readings have no boards")
    return readings


def readings_to_coco(readings: dict, record: dict, classes: tuple[str, ...]) -> dict:
    """The COCO annotation the readings describe, keyed by the record's own file names."""
    boards = {board["id"]: board for board in record.get("boards", [])}
    images = []
    annotations = []
    seen: set[str] = set()
    for index, entry in enumerate(readings["boards"], start=1):
        board_id = entry.get("id")
        if board_id not in boards:
            raise CorpusError(f"the readings name {board_id}, which the record does not hold out")
        if board_id in seen:
            raise CorpusError(f"the readings name {board_id} twice")
        seen.add(board_id)
        board = boards[board_id]
        width = board["pixels"]["width"]
        height = board["pixels"]["height"]

        quad = _quad(entry.get("quad"), board_id)
        squares = entry.get("squares")
        if not isinstance(squares, dict) or not squares:
            raise CorpusError(f"the readings record no pieces for {board_id}")
        images.append({
            "id": index,
            "file_name": board["file"],
            "width": width,
            "height": height,
            "quad": quad,
        })
        for square, piece in sorted(squares.items()):
            if piece not in classes:
                raise CorpusError(f"{board_id} {square}: {piece!r} is not one of the twelve")
            box = square_box(quad, square, width, height)
            annotations.append({
                "id": len(annotations) + 1,
                "image_id": index,
                "category_id": list(classes).index(piece),
                "bbox": box,
                "area": round(box[2] * box[3], 2),
                "iscrowd": 0,
                "segmentation": [],
                "square": square,
            })
    missing = sorted(set(boards) - seen)
    if missing:
        raise CorpusError(f"the readings leave {missing} unread; every held-out board needs its boxes")
    return {
        "info": {
            "description": "The owner's held-out photographs and their twelve-class boxes (issue #65)",
            "convention": "A box is the square the piece stands on, mapped through the playing "
                          "surface's four corners: the annotation says which square holds which "
                          "piece, which is the question the owner's bar asks",
            "readings": "tools/detector-corpus/held-out-readings.json",
        },
        "licenses": [],
        "categories": [{"id": index, "name": name, "supercategory": "chess-piece"}
                       for index, name in enumerate(classes)],
        "images": images,
        "annotations": annotations,
    }


def _quad(quad: object, board_id: str) -> dict[str, tuple[float, float]]:
    if not isinstance(quad, dict):
        raise CorpusError(f"{board_id}: the readings record no corners for the playing surface")
    corners = {}
    for key in ("tl", "tr", "br", "bl"):
        point = quad.get(key)
        if (not isinstance(point, list) or len(point) != 2
                or not all(isinstance(value, (int, float)) for value in point)):
            raise CorpusError(f"{board_id}: the readings' {key} corner is not a point")
        x, y = float(point[0]), float(point[1])
        if not (0.0 <= x <= 1.0 and 0.0 <= y <= 1.0):
            raise CorpusError(f"{board_id}: the readings' {key} corner is outside the photo")
        corners[key] = (x, y)
    return corners


def square_box(quad: dict[str, tuple[float, float]], square: str, width: int,
               height: int) -> list[float]:
    """The square's box in pixels: the four mapped corners, as the rectangle they sit in."""
    file_index = FILES.index(square[0])
    rank_index = int(square[1]) - 1
    if not 0 <= rank_index <= 7:
        raise CorpusError(f"{square}: not a square of the board")
    left, top = _point(quad, file_index / 8, 1 - (rank_index + 1) / 8)
    right, bottom = _point(quad, (file_index + 1) / 8, 1 - rank_index / 8)
    return [round(min(left, right) * width, 2), round(min(top, bottom) * height, 2),
            round(abs(right - left) * width, 2), round(abs(bottom - top) * height, 2)]


def _point(quad: dict[str, tuple[float, float]], u: float, v: float) -> tuple[float, float]:
    """The point at (u, v) of the playing surface, projected through the quad's four corners.

    A homography, not a bilinear blend: the corners of a photographed board are not a parallelogram,
    and a blend would place the far rank's squares too close together.
    """
    (x0, y0), (x1, y1) = quad["tl"], quad["tr"]
    (x2, y2), (x3, y3) = quad["br"], quad["bl"]
    dx1, dy1 = x1 - x2, y1 - y2
    dx2, dy2 = x3 - x2, y3 - y2
    dx3, dy3 = x0 - x1 + x2 - x3, y0 - y1 + y2 - y3
    denominator = dx1 * dy2 - dx2 * dy1
    if denominator == 0:
        raise CorpusError("the readings' four corners do not bound a quadrilateral")
    g = (dx3 * dy2 - dx2 * dy3) / denominator
    h = (dx1 * dy3 - dx3 * dy1) / denominator
    a = x1 - x0 + g * x1
    b = x3 - x0 + h * x3
    c = x0
    d = y1 - y0 + g * y1
    e = y3 - y0 + h * y3
    f = y0
    denominator = g * u + h * v + 1
    return ((a * u + b * v + c) / denominator, (d * u + e * v + f) / denominator)
