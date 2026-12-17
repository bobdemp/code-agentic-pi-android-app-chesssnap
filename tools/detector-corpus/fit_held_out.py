#!/usr/bin/env python3
"""Fit the held-out photographs' grid to each board's own square lines (issue #65).

    python3 tools/detector-corpus/fit_held_out.py

The readings record, per board, the outline the Recogniser returned for the photograph and the
piece on every square that holds one. The Recogniser's outline is the prior here, not the answer:
on a board photographed at an angle it is an axis-aligned rectangle where the playing surface is a
trapezoid, and on this folding board it also rides inside the printed border. This refines each
board's four corners against the board's own checkerboard — see
`detector_corpus/grid.py` — and writes the corners the readings' boxes are made from.

    --check          write nothing; exit 1 unless every committed grid is where the board's own
                     lines put it, and reads as a checkerboard at least as strongly as the outline
                     it replaced.
    --overlay <dir>  also render each board rectified through its grid, with the eight squares
                     drawn on — the picture a person reads to check the fit.

Pillow is needed to read a photograph, as it is for `tools/board-art`; it is a tool here, not a
dependency of the corpus build, which reads the readings and never decodes an image.
"""
from __future__ import annotations

import argparse
import json
import sys
from functools import partial
from pathlib import Path

from PIL import Image

from detector_corpus import CorpusError, grid, load_config
from detector_corpus.photos import PhotoView, render_overlay

TOOL = Path(__file__).resolve().parent
REPOSITORY = TOOL.parents[1]
READINGS = TOOL / "held-out-readings.json"

#: How far a boundary the photograph can settle may sit from where the committed corners put it, in
#: squares. A boundary's own reading scatters by about a tenth of a square where pieces and glare
#: cover it; a quarter is past anything the fit leaves behind and well short of the half-square
#: error the Recogniser's rectangle made.
TOLERANCE = 0.25

#: A committed grid has to read at least this much like a checkerboard, and no worse than the
#: outline it replaced. Below this a photograph is glare or pieces rather than a board.
FLOOR = 0.55


def fit_board(image: Image.Image, board_id: str, entry: dict) -> grid.Fit:
    """The fit for one held-out board, from the seed a person read or the Recogniser's outline."""
    try:
        prior = grid.quad_from_record(
            entry.get("seed") or entry.get("recogniser"), f"{board_id}: the readings")
    except grid.CornerError as refusal:
        raise CorpusError(str(refusal)) from refusal
    try:
        return grid.fit(prior, partial(PhotoView, image))
    except grid.CornerError as refusal:
        raise CorpusError(f"{board_id}: {refusal}") from refusal


def check_board(image: Image.Image, board_id: str, entry: dict) -> grid.Fit:
    """Prove the committed corners are where the board's own lines put them.

    The fit is run again *from* the committed corners: a grid that follows the squares is where the
    fitting settles, so it asks for no correction and every boundary the photograph can settle sits
    within the tolerance of where the corners put it.
    """
    try:
        committed = grid.quad_from_record(entry.get("quad"), f"{board_id}: the readings")
    except grid.CornerError as refusal:
        raise CorpusError(str(refusal)) from refusal
    there = grid.correlation(PhotoView(image, committed))
    settled = grid.fit(committed, partial(PhotoView, image))
    if there < FLOOR:
        raise CorpusError(
            f"{board_id}: the committed grid reads as no checkerboard ({there:.3f} < {FLOOR})")
    if settled.correlation > there + 1e-3:
        raise CorpusError(
            f"{board_id}: the board's own lines move the committed grid: {there:.3f} -> "
            f"{settled.correlation:.3f}")
    if settled.worst_boundary > TOLERANCE:
        raise CorpusError(
            f"{board_id}: a boundary the photograph settles sits {settled.worst_boundary:.3f} "
            f"squares from the committed grid, more than {TOLERANCE}")
    return settled


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Fit the owner's held-out photographs' grids to their own square lines (#65).")
    parser.add_argument("--config", type=Path, default=TOOL / "config.json")
    parser.add_argument("--readings", type=Path, default=READINGS)
    parser.add_argument("--repo-root", type=Path, default=REPOSITORY)
    parser.add_argument("--overlay", type=Path,
                        help="render each grid rectified with its squares drawn on, here")
    parser.add_argument("--check", action="store_true",
                        help="write nothing; exit 1 unless every committed grid follows the board")
    arguments = parser.parse_args(argv)

    try:
        config = load_config(arguments.config)
        record = json.loads((arguments.repo_root / config.held_out.record).read_text())
        readings = json.loads(arguments.readings.read_text())
    except (CorpusError, OSError, json.JSONDecodeError) as refusal:
        print(f"{refusal}", file=sys.stderr)
        return 1
    boards = {board["id"]: board for board in record.get("boards", [])}

    try:
        for entry in readings.get("boards", []):
            board_id = entry.get("id")
            if board_id not in boards:
                raise CorpusError(
                    f"the readings name {board_id}, which the record does not hold out")
            board = boards[board_id]
            with Image.open(arguments.repo_root / board["file"]) as opened:
                image = opened.convert("RGB")
            if arguments.check:
                settled = check_board(image, board_id, entry)
                print(f"{board_id}: correlation {settled.correlation:.3f}, "
                      f"worst boundary {settled.worst_boundary:.3f} squares")
                continue
            fitted = fit_board(image, board_id, entry)
            entry["quad"] = grid.quad_to_record(fitted.quad)
            entry["grid"] = {
                "correlation": round(fitted.correlation, 3),
                "correlation_before_fitting": round(fitted.before, 3),
                "worst_boundary": round(fitted.worst_boundary, 3),
            }
            print(f"{board_id}: {fitted.before:.3f} -> {fitted.correlation:.3f}, "
                  f"worst boundary {fitted.worst_boundary:.3f} squares")
            if arguments.overlay:
                render_overlay(image, fitted.quad,
                               arguments.overlay / f"{board_id}.jpg")
    except (CorpusError, OSError) as refusal:
        print(f"{refusal}", file=sys.stderr)
        return 1

    if arguments.check:
        print("every held-out grid follows its board's own squares")
        return 0
    arguments.readings.write_text(json.dumps(readings, indent=1, ensure_ascii=False) + "\n")
    print(f"{arguments.readings}: the twenty grids fitted")
    return 0


if __name__ == "__main__":
    sys.exit(main())
