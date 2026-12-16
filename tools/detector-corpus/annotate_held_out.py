#!/usr/bin/env python3
"""Write the held-out photographs' twelve-class annotation from the committed readings.

    python3 tools/detector-corpus/annotate_held_out.py

The readings are `tools/detector-corpus/held-out-readings.json`: per board, the playing surface's
four corners and the piece on every square that holds one. This turns them into the COCO file the
corpus build stages as its measurement split. `--check` writes nothing and exits 1 when the committed
annotation is not what the readings make, which is what the test suite runs.
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from detector_corpus import CorpusError, load_config
from detector_corpus.annotation import load_readings, readings_to_coco

TOOL = Path(__file__).resolve().parent
REPOSITORY = TOOL.parents[1]
READINGS = TOOL / "held-out-readings.json"


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Write the owner's held-out photographs' twelve-class annotation (#65).")
    parser.add_argument("--config", type=Path, default=TOOL / "config.json")
    parser.add_argument("--readings", type=Path, default=READINGS)
    parser.add_argument("--repo-root", type=Path, default=REPOSITORY)
    parser.add_argument("--check", action="store_true",
                        help="write nothing; exit 1 if the committed annotation is out of date")
    arguments = parser.parse_args(argv)

    try:
        config = load_config(arguments.config)
        readings = load_readings(arguments.readings)
        record = json.loads((arguments.repo_root / config.held_out.record).read_text())
        coco = readings_to_coco(readings, record, config.classes)
    except (CorpusError, OSError, json.JSONDecodeError) as refusal:
        print(f"{refusal}", file=sys.stderr)
        return 1

    target = arguments.repo_root / config.held_out.annotation
    text = json.dumps(coco, indent=1) + "\n"
    if arguments.check:
        if not target.is_file() or target.read_text() != text:
            print(f"{target} is not what {arguments.readings} makes; run this without --check",
                  file=sys.stderr)
            return 1
        print(f"{target} is the annotation {arguments.readings} makes")
        return 0

    target.write_text(text)
    print(f"{target}: {len(coco['images'])} photographs, {len(coco['annotations'])} boxes")
    return 0


if __name__ == "__main__":
    sys.exit(main())
