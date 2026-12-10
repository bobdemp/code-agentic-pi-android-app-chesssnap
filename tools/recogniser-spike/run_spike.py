"""Measure the two candidate classifiers over the fixture boards.

This is the reported spike harness, not a build gate.  It finds the board in each fixture,
warps the playing surface to 64 squares, reads occupancy with chesscog's MIT occupancy
classifier (the permissive occupancy stage the composition needs; zochess's own detector is
AGPL and is not used), then classifies the occupied squares with each candidate's piece
classifier.  It writes:

* ``predictions.json`` -- the seam-shaped result for every fixture and candidate, replayed by
  ``app/src/test/java/com/chesssnap/recognition/SpikeHarnessTest.kt``;
* ``measurements.md`` -- per-square accuracy, per-board correctness and per-scan latency.

Run it once with the models in ``models/`` (``./fetch_models.sh`` supplies them; nothing is
downloaded while this script runs).  The script performs no training and calls no service.

    python run_spike.py --repeats 3
"""

from __future__ import annotations

import argparse
import json
import statistics
import time
from pathlib import Path

import chess
import cv2
import numpy as np

from classifiers import ChesscogClassifier, ZochessClassifier, chesscog_piece_crop
from geometry import find_board, occupancy_crop, piece_crop, square_name, warp_board

FEN_TO_LABEL = {
    "p": "black-pawn",
    "n": "black-knight",
    "b": "black-bishop",
    "r": "black-rook",
    "q": "black-queen",
    "k": "black-king",
    "P": "white-pawn",
    "N": "white-knight",
    "B": "white-bishop",
    "R": "white-rook",
    "Q": "white-queen",
    "K": "white-king",
}


def expected_squares(fen: str, orientation: str) -> dict[str, str | None]:
    """The expected piece label (or None) of every algebraic square."""
    board = chess.Board(fen)
    expected: dict[str, str | None] = {}
    for row in range(8):
        for col in range(8):
            name = square_name(row, col, orientation)
            piece = board.piece_at(chess.parse_square(name))
            expected[name] = FEN_TO_LABEL[piece.symbol()] if piece else None
    return expected


def read_candidate(
    warp_rgb: np.ndarray,
    occupancy_model: ChesscogClassifier,
    piece_model: ZochessClassifier | ChesscogClassifier,
    crop,
    orientation: str,
):
    """Occupancy first, then one piece prediction per occupied square."""
    occupancy_crops = [occupancy_crop(warp_rgb, row, col) for row in range(8) for col in range(8)]
    _, occupancy_probabilities = occupancy_model.predict_occupancy(occupancy_crops)
    squares: dict[str, dict] = {}

    occupied = []
    for index in range(64):
        row, col = divmod(index, 8)
        name = square_name(row, col, orientation)
        occupied_probability = float(occupancy_probabilities[index, 1])
        if occupied_probability >= 0.5:
            occupied.append((name, row, col, occupied_probability))
        else:
            squares[name] = {"piece": None, "confidence": round(1.0 - occupied_probability, 4)}

    labels, probabilities = piece_model.predict([crop(warp_rgb, row, col) for _, row, col, _ in occupied])
    for (name, _, _, occupied_probability), label, probability_row in zip(occupied, labels, probabilities):
        squares[name] = {
            "piece": label,
            "confidence": round(occupied_probability * float(probability_row.max()), 4),
        }

    return {name: squares[name] for name in sorted(squares)}


def score(predicted: dict[str, dict], expected: dict[str, str | None]) -> dict:
    square_ok = sum(1 for name, piece in expected.items() if predicted[name]["piece"] == piece)
    pieces_n = sum(1 for piece in expected.values() if piece is not None)
    pieces_ok = sum(
        1 for name, piece in expected.items() if piece is not None and predicted[name]["piece"] == piece
    )
    empty_n = 64 - pieces_n
    empty_ok = sum(
        1 for name, piece in expected.items() if piece is None and predicted[name]["piece"] is None
    )
    return {
        "square_ok": square_ok,
        "square_total": 64,
        "piece_ok": pieces_ok,
        "piece_total": pieces_n,
        "empty_ok": empty_ok,
        "empty_total": empty_n,
        "board_correct": square_ok == 64,
    }


def timed(function, repeats: int):
    """Run [function] [repeats] times and return its last result and the median milliseconds."""
    durations = []
    result = None
    for _ in range(repeats):
        started = time.perf_counter()
        result = function()
        durations.append((time.perf_counter() - started) * 1000.0)
    return result, statistics.median(durations)


def percent(ok: int, total: int) -> str:
    if not total:
        return "n/a"
    tenths = int((1000.0 * ok / total) + 0.5)
    return f"{tenths / 10:.1f}%"


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parent)
    parser.add_argument("--models", type=Path, default=None)
    parser.add_argument("--out", type=Path, default=None)
    parser.add_argument("--summary", type=Path, default=None)
    parser.add_argument("--repeats", type=int, default=3)
    parser.add_argument("--only", action="append", help="measure only this fixture id")
    parser.add_argument(
        "--crop",
        choices=("adaptive", "square"),
        default="adaptive",
        help="adaptive uses the board's far/near ratio; square is the baseline square-only crop",
    )
    args = parser.parse_args()

    root = args.root
    models = args.models or root / "models"
    out_path = args.out or root / "predictions.json"
    summary_path = args.summary or root / "measurements.md"

    manifest = json.loads((root / "manifest.json").read_text(encoding="utf-8"))
    fixtures = [
        fixture
        for fixture in manifest["fixtures"]
        if not args.only or fixture["id"] in args.only
    ]
    orientation = manifest.get("orientation", "WHITE_AT_BOTTOM")
    crop_mode = args.crop

    print("loading zochess piece classifier ...")
    zochess = ZochessClassifier(str(models / "zochess-piece-classifier.onnx"))
    print("loading chesscog piece and occupancy classifiers ...")
    chesscog = ChesscogClassifier(
        str(models / "chesscog/piece/InceptionV3.pt"),
        str(models / "chesscog/occupancy/ResNet.pt"),
    )

    # The occupancy stage is shared, so a separate batch benchmark isolates the piece model.
    first_image = cv2.imread(str(root / fixtures[0]["file"]))
    if first_image is None:
        raise SystemExit(f"cannot read {fixtures[0]['file']}")
    first_quad, first_diagnostics = find_board(first_image)
    first_warp = cv2.cvtColor(warp_board(first_image, first_quad), cv2.COLOR_BGR2RGB)
    first_tilt = float(first_diagnostics["tilt"])
    benchmark_names = [(row, col) for row in range(4) for col in range(8)]
    benchmark_tilt = first_tilt if args.crop == "adaptive" else 1.0
    zochess_crop = lambda row, col: piece_crop(first_warp, row, col, tilt=benchmark_tilt)
    _, z_piece_ms = timed(
        lambda: zochess.predict([zochess_crop(row, col) for row, col in benchmark_names]),
        args.repeats,
    )
    _, c_piece_ms = timed(
        lambda: chesscog.predict(
            [chesscog_piece_crop(first_warp, row, col) for row, col in benchmark_names]
        ),
        args.repeats,
    )
    piece_benchmark = {"zochess": round(z_piece_ms, 1), "chesscog": round(c_piece_ms, 1)}

    records = []
    for fixture in fixtures:
        image = cv2.imread(str(root / fixture["file"]))
        if image is None:
            raise SystemExit(f"cannot read {fixture['file']}")

        started = time.perf_counter()
        quad, diagnostics = find_board(image)
        detect_ms = (time.perf_counter() - started) * 1000.0
        warp, warp_ms = timed(lambda: warp_board(image, quad), args.repeats)
        warp_rgb = cv2.cvtColor(warp, cv2.COLOR_BGR2RGB)

        expected = expected_squares(fixture["fen"], orientation)
        tilt = float(diagnostics["tilt"])
        crop_tilt = tilt if crop_mode == "adaptive" else 1.0
        z_predicted, z_read_ms = timed(
            lambda: read_candidate(
                warp_rgb, chesscog, zochess,
                lambda warp, row, col: piece_crop(warp, row, col, tilt=crop_tilt),
                orientation,
            ),
            args.repeats,
        )
        c_predicted, c_read_ms = timed(
            lambda: read_candidate(
                warp_rgb, chesscog, chesscog, chesscog_piece_crop, orientation
            ),
            args.repeats,
        )

        height, width = image.shape[:2]
        records.append(
            {
                "id": fixture["id"],
                "file": fixture["file"],
                "fen": fixture["fen"],
                "orientation": orientation,
                "detected_quad": [
                    [round(float(x) / width, 6), round(float(y) / height, 6)] for x, y in quad
                ],
                "detection": {key: round(float(value), 4) for key, value in diagnostics.items()},
                "candidates": {
                    "zochess": {
                        "squares": z_predicted,
                        "scores": score(z_predicted, expected),
                        "timings_ms": {
                            "detect": round(detect_ms, 1),
                            "warp": round(warp_ms, 1),
                            "read": round(z_read_ms, 1),
                            "total": round(detect_ms + warp_ms + z_read_ms, 1),
                        },
                    },
                    "chesscog": {
                        "squares": c_predicted,
                        "scores": score(c_predicted, expected),
                        "timings_ms": {
                            "detect": round(detect_ms, 1),
                            "warp": round(warp_ms, 1),
                            "read": round(c_read_ms, 1),
                            "total": round(detect_ms + warp_ms + c_read_ms, 1),
                        },
                    },
                },
            }
        )
        z_scores = records[-1]["candidates"]["zochess"]["scores"]
        c_scores = records[-1]["candidates"]["chesscog"]["scores"]
        print(
            f"{fixture['id']}: zochess {z_scores['square_ok']}/64 "
            f"pieces {z_scores['piece_ok']}/{z_scores['piece_total']} | "
            f"chesscog {c_scores['square_ok']}/64 pieces {c_scores['piece_ok']}/{c_scores['piece_total']}"
        )

    output = {
        "description": "Recorded recogniser spike results, replayed through BoardRecogniser by SpikeHarnessTest.",
        "canvas": 1600,
        "square_px": 100,
        "board_origin_px": 400,
        "fixtures": records,
    }
    out_path.write_text(json.dumps(output, indent=2) + "\n", encoding="utf-8")
    summary_path.write_text(
        render_summary(records, args.repeats, piece_benchmark, crop_mode), encoding="utf-8"
    )
    print(f"wrote {out_path} and {summary_path}")


def render_summary(
    records: list[dict], repeats: int, piece_benchmark: dict, crop_mode: str
) -> str:
    lines = [
        "# Recogniser spike measurements",
        "",
        "Generated by `run_spike.py`; the fixture manifest records the photos and their FENs.",
        f"Crop mode: **{crop_mode}**. Latency is the median of {repeats} runs for warp and read;",
        "detection is a single run. Measured on the machine that ran the spike, CPU only.",
        "The occupancy stage is chesscog's MIT occupancy classifier for both candidates.",
        "",
        "## Accuracy",
        "",
        "| Fixture | Candidate | Squares | Pieces | Empty | Board exactly right |",
        "|---|---|---|---|---|---|",
    ]
    for record in records:
        for candidate in ("zochess", "chesscog"):
            scores = record["candidates"][candidate]["scores"]
            lines.append(
                f"| {record['id']} | {candidate} | "
                f"{scores['square_ok']}/64 ({percent(scores['square_ok'], 64)}) | "
                f"{scores['piece_ok']}/{scores['piece_total']} "
                f"({percent(scores['piece_ok'], scores['piece_total'])}) | "
                f"{scores['empty_ok']}/{scores['empty_total']} "
                f"({percent(scores['empty_ok'], scores['empty_total'])}) | "
                f"{'yes' if scores['board_correct'] else 'no'} |"
            )

    lines += [
        "",
        "## Totals",
        "",
        "| Candidate | Squares | Pieces | Empty | Boards exactly right |",
        "|---|---|---|---|---|",
    ]
    for candidate in ("zochess", "chesscog"):
        totals = {
            key: sum(r["candidates"][candidate]["scores"][key] for r in records)
            for key in ("square_ok", "piece_ok", "piece_total", "empty_ok", "empty_total")
        }
        boards = sum(1 for r in records if r["candidates"][candidate]["scores"]["board_correct"])
        lines.append(
            f"| {candidate} | {totals['square_ok']}/{64 * len(records)} "
            f"({percent(totals['square_ok'], 64 * len(records))}) | "
            f"{totals['piece_ok']}/{totals['piece_total']} "
            f"({percent(totals['piece_ok'], totals['piece_total'])}) | "
            f"{totals['empty_ok']}/{totals['empty_total']} "
            f"({percent(totals['empty_ok'], totals['empty_total'])}) | "
            f"{boards}/{len(records)} |"
        )

    lines += [
        "",
        "## Per-scan latency",
        "",
        "A scan is find-board + warp + occupancy + piece classification, in milliseconds.",
        "",
        "| Fixture | Candidate | Detect | Warp | Read (occupancy + pieces) | Total |",
        "|---|---|---|---|---|---|",
    ]
    for record in records:
        for candidate in ("zochess", "chesscog"):
            timings = record["candidates"][candidate]["timings_ms"]
            lines.append(
                f"| {record['id']} | {candidate} | {timings['detect']} | {timings['warp']} | "
                f"{timings['read']} | {timings['total']} |"
            )

    lines += [
        "",
        "| Candidate | Median read | Median total | 32 piece crops, batch |",
        "|---|---|---|---|",
    ]
    for candidate in ("zochess", "chesscog"):
        reads = [r["candidates"][candidate]["timings_ms"]["read"] for r in records]
        totals = [r["candidates"][candidate]["timings_ms"]["total"] for r in records]
        lines.append(
            f"| {candidate} | {statistics.median(reads):.0f} ms | "
            f"{statistics.median(totals):.0f} ms | {piece_benchmark[candidate]:.0f} ms |"
        )

    lines += [
        "",
        "## Board detection",
        "",
        "| Fixture | Checker contrast | Board area | Far/near edge | Refined score | Quad (fractions of the photo) |",
        "|---|---|---|---|---|---|",
    ]
    for record in records:
        quad = ", ".join(f"({x:.3f}, {y:.3f})" for x, y in record["detected_quad"])
        detection = record["detection"]
        lines.append(
            f"| {record['id']} | {detection['checker']:.3f} | {detection['area']:.3f} | "
            f"{detection['tilt']:.3f} | {detection['score']:.3f} | {quad} |"
        )

    lines += [
        "",
        "Detection is the Python prototype: an 1100 px downscale, contour proposals, and a grid",
        "refinement. The timings above are prototype timings, not the cost of the eventual",
        "Kotlin/OpenCV implementation.",
        "",
    ]
    return "\n".join(lines)


if __name__ == "__main__":
    main()
