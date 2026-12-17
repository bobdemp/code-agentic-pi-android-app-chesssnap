#!/usr/bin/env python3
"""Run the GPU memory probe the runbook starts with, and record what actually happened.

It builds RF-DETR Small at 512x512 and Nano at 384x384, and asks each one — with gradient
checkpointing on — whether a train step fits the owner's 4 GB GPU, first with RF-DETR's own
auto-batch probe and then at batch 1. It trains nothing: no photograph is read and no epoch runs.
The record it writes is `probe-record.json`, which the runbook quotes and the training run follows.

    tools/detector/.venv/bin/python tools/detector/run_probe.py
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
from detector.probe import write_probe_record  # noqa: E402


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--recipe", type=Path, default=TOOL / "config.json")
    parser.add_argument("--out", type=Path, default=TOOL / "probe-record.json")
    args = parser.parse_args(argv)

    try:
        recipe = load_recipe(args.recipe)
        record = write_probe_record(recipe, args.out)
    except RecipeError as error:
        print(f"refused: {error}", file=sys.stderr)
        return 1

    for attempt in record["attempts"]:
        peak = attempt["peak_bytes"]
        peak_text = f"{peak / 1024 / 1024:.0f} MiB" if peak is not None else "no reading"
        outcome = f"fitted, batch {attempt['settled_batch']}" if attempt["fit"] else "did not fit"
        print(
            f"{attempt['size']} at {attempt['resolution']}, batch "
            f"{attempt['batch_size']}: {outcome} (peak {peak_text})"
        )
    decision = record["decision"]
    if decision["refused"]:
        print(f"refused: {decision['reason']}")
    else:
        print(
            f"decision: {decision['size']} at {decision['resolution']}x{decision['resolution']}, "
            f"batch {decision['batch_size']} — {decision['reason']}"
        )
    print(f"recorded in {args.out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
