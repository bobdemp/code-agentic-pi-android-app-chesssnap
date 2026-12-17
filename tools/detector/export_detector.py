#!/usr/bin/env python3
"""Export the trained detector: int8 ONNX, FP32 graph recorded, calibrated on held-out photos.

The steps the spec fixes: the int8 graph is derived from the FP32 graph RF-DETR's export writes
beside it, and its activation ranges come from the twenty held-out deployment-domain photographs —
the owner's own boards, which the corpus never trains on and never tunes on.

The score floor the app decodes with is tuned on the corpus's validation split here, over the
recipe's threshold grid, by detection F1, and written into `export.json` with the graphs.

    tools/detector/.venv/bin/python tools/detector/export_detector.py \\
        --checkpoint build/detector-corpus/runs/small/checkpoint_best_total.pth --size small
"""
from __future__ import annotations

import argparse
import sys
from pathlib import Path

TOOL = Path(__file__).resolve().parent
REPO = TOOL.parents[1]
if str(TOOL) not in sys.path:
    sys.path.insert(0, str(TOOL))

from detector.config import load_recipe  # noqa: E402
from detector.errors import RecipeError  # noqa: E402
from detector.evaluate import DetectorSession, load_coco_truth, tune_detection_threshold  # noqa: E402
from detector.export import export_to_onnx, stage_calibration_photographs, write_export_record  # noqa: E402


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--recipe", type=Path, default=TOOL / "config.json")
    parser.add_argument("--repo-root", type=Path, default=REPO)
    parser.add_argument("--size", choices=("small", "nano"), default="small")
    parser.add_argument("--checkpoint", type=Path, required=True)
    parser.add_argument("--out", type=Path, default=None,
                        help="export directory; defaults to build/detector-corpus/export/<size>")
    parser.add_argument("--tune-on", type=Path, default=None,
                        help="the validation split to tune the score floor on; defaults to the "
                             "staged corpus's valid/")
    args = parser.parse_args(argv)

    try:
        recipe = load_recipe(args.recipe)
        repo = args.repo_root
        out_dir = args.out or repo / "build/detector-corpus/export" / args.size
        staging = repo / "build/detector-corpus/calibration"

        calibrated_on = stage_calibration_photographs(recipe, repo, staging)
        print(f"calibration: {len(calibrated_on)} held-out deployment-domain photographs staged "
              f"in {staging}")

        exported = export_to_onnx(recipe, args.size, args.checkpoint, out_dir, staging)
        print(f"wrote {exported['fp32_path']} "
              f"({exported['fp32_bytes'] // 1024 // 1024} MB, FP32 source)")
        print(f"wrote {exported['int8_path']} "
              f"({exported['int8_bytes'] // 1024 // 1024} MB, int8)")

        valid_dir = args.tune_on or repo / recipe.training.corpus_dir / "valid"
        annotations = Path(valid_dir) / "_annotations.coco.json"
        if not annotations.is_file():
            raise RecipeError(
                f"{annotations}: the score floor is tuned on the validation split; build the corpus "
                f"first")
        truth = load_coco_truth(annotations)
        session = DetectorSession(exported["int8_path"], score_floor=0.0)
        detections = {name: session.detect(Path(valid_dir) / name)[0] for name in truth}
        score_floor = tune_detection_threshold(recipe, truth, detections)
        print(f"score floor tuned on the validation split: {score_floor}")

        record = write_export_record(
            recipe, args.size, out_dir, exported, calibrated_on, score_floor=score_floor)
    except RecipeError as error:
        print(f"refused: {error}", file=sys.stderr)
        return 1

    print(f"wrote {Path(out_dir) / 'export.json'}")
    print(f"int8 SHA-256 {record['int8']['sha256']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
