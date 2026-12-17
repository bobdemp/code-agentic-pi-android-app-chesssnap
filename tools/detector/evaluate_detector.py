#!/usr/bin/env python3
"""Replay an exported ONNX detector through the fixture report, in its own columns.

Every fixture board — the spike's six photographs, the owner's board and the twenty held out — is
read the way the app reads a Scan: the photo resized to the graph's input and ImageNet-normalised,
the graph's two answers decoded by name with per-class sigmoid and the tuned floor, each detection
placed on the square its box's base stands on, and the squares scored by `AccuracyReport.kt`'s own
columns. The report is `fixtures.md` by default; its rows are comparable with the rows the two
classifiers it replaces are measured by.

    tools/detector/.venv/bin/python tools/detector/evaluate_detector.py \\
        --onnx build/detector-corpus/export/small/detector-small_int8.onnx \\
        --export-record build/detector-corpus/export/small/export.json
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

TOOL = Path(__file__).resolve().parent
REPO = TOOL.parents[1]
if str(TOOL) not in sys.path:
    sys.path.insert(0, str(TOOL))

from detector.config import load_recipe  # noqa: E402
from detector.errors import RecipeError  # noqa: E402
from detector.evaluate import (  # noqa: E402
    DetectorSession,
    evaluate_boards,
    fixture_boards,
    owner_standing,
    render_report,
)
from detector.export import load_export_record, verify_graph  # noqa: E402
from detector.recipe import run_record  # noqa: E402
from detector.records import read_json_object  # noqa: E402


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--recipe", type=Path, default=TOOL / "config.json")
    parser.add_argument("--repo-root", type=Path, default=REPO)
    parser.add_argument("--onnx", type=Path, required=True, help="the exported int8 ONNX file")
    parser.add_argument("--export-record", type=Path, required=True,
                        help="export.json: the score floor tuned on the validation split")
    parser.add_argument("--out", type=Path, default=None,
                        help="report path; defaults to build/detector-corpus/fixtures.md")
    parser.add_argument("--run-record", type=Path, default=None,
                        help="the run's run.json, completed with this report's rows")
    args = parser.parse_args(argv)

    try:
        recipe = load_recipe(args.recipe)
        repo = args.repo_root
        record = load_export_record(recipe, args.export_record)
        # The report names the graph it replayed by its SHA-256; hashing the file makes that name
        # true rather than a claim the export record makes about some other file.
        verify_graph(args.onnx, record)

        boards = fixture_boards(repo)
        detector = DetectorSession(args.onnx, score_floor=float(record["score_floor"]))
        scores = evaluate_boards(boards, detector)
        report = render_report(scores, exported=record, owner_standing=owner_standing(repo))
        out = args.out or repo / "build/detector-corpus/fixtures.md"
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(report)
        print(report)
        print(f"report written to {out}")

        if args.run_record is not None:
            partial = read_json_object(args.run_record, "run record")
            completed = run_record(
                recipe,
                record["model"]["name"],
                on_device=partial["on_device"],
                epochs=partial["epochs"],
                batch_size=partial["batch_size"],
                grad_accum_steps=partial["grad_accum_steps"],
                vram_bytes=partial["vram_bytes"],
                train_seconds=partial["train_seconds"],
                finished_at=partial["finished_at"],
                validation=partial["validation"],
                export=record,
                fixture_report_path=str(out),
                fixture_rows=[score.row() for score in scores],
            )
            args.run_record.write_text(json.dumps(completed, indent=2) + "\n")
            print(f"run record completed in {args.run_record}")
    except RecipeError as error:
        print(f"refused: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
