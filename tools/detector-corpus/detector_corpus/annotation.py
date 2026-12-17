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

from . import grid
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
            "convention": "A box is the square the piece stands on — that square's own four "
                          "corners, mapped through the playing surface's four corners, as the "
                          "upright rectangle they sit in — so the annotation says which square "
                          "holds which piece, which is the question the owner's bar asks",
            "readings": "tools/detector-corpus/held-out-readings.json",
        },
        "licenses": [],
        "categories": [{"id": index, "name": name, "supercategory": "chess-piece"}
                       for index, name in enumerate(classes)],
        "images": images,
        "annotations": annotations,
    }


def _quad(quad: object, board_id: str) -> dict[str, list[float]]:
    """The readings' four corners, refused when they are not four points inside the photograph.

    Written out as lists, as JSON has them: the annotation this makes is committed, so reading it
    back has to give what it wrote. `CornerError` is already a `CorpusError`: the refusal says
    which corner of which board is wrong, and carries on out.
    """
    corners = grid.quad_from_record(quad, f"{board_id}: the readings")
    return {key: [x, y] for key, (x, y) in zip(grid.CORNERS, corners, strict=True)}


def square_box(quad: dict[str, tuple[float, float]], square: str, width: int,
               height: int) -> list[float]:
    """The square's box in pixels: the upright rectangle its four projected corners sit in.

    All four corners, not the two on the diagonal: the grid follows the board's own square lines,
    so on a photograph taken at an angle a square is a quadrilateral the upright rectangle of its
    diagonal cuts the corners off — a quarter of the square on the steepest board, and the piece
    with it.
    """
    file_index = FILES.index(square[0])
    rank_index = int(square[1]) - 1
    if not 0 <= rank_index <= 7:
        raise CorpusError(f"{square}: not a square of the board")
    homography = _homography(quad)
    near, far = file_index / 8, (file_index + 1) / 8
    top, bottom = 1 - (rank_index + 1) / 8, 1 - rank_index / 8
    corners = [grid.project(homography, u, v)
               for u in (near, far) for v in (top, bottom)]
    xs = [x for x, _ in corners]
    ys = [y for _, y in corners]
    return [round(min(xs) * width, 2), round(min(ys) * height, 2),
            round((max(xs) - min(xs)) * width, 2), round((max(ys) - min(ys)) * height, 2)]


def _homography(quad: dict[str, tuple[float, float]]) -> tuple[float, ...]:
    """The homography taking the playing surface's (u, v) to the photograph's fractions."""
    return grid.coefficients([quad[key] for key in grid.CORNERS])
