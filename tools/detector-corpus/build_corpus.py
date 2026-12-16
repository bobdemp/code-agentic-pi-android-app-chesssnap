#!/usr/bin/env python3
"""Build the ChessSnap detector's training corpus.

    python3 tools/detector-corpus/build_corpus.py

The staging area defaults to `build/detector-corpus/`, which git ignores: the archives are gigabytes
of third-party photographs and never enter the repository. What is committed is this tooling, the
config and the README.

The Roboflow source is supplied by the owner, either way: set `ROBOFLOW_API_KEY` and this run
exports and downloads it, or save the dataset's COCO export where the refusal tells you to put it
(or pass `--roboflow-archive`). A missing archive is exit 2, with the two routes named, and writes
nothing. Any other refusal is exit 1 and also writes nothing.
"""
from __future__ import annotations

import argparse
import os
import sys
from pathlib import Path

from detector_corpus import CorpusError, HandoffNeeded, build_corpus
from detector_corpus.archives import ARCHIVE_FLAGS

TOOL = Path(__file__).resolve().parent
REPOSITORY = TOOL.parents[1]


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Build the detector's twelve-class training corpus from the two public sources.")
    parser.add_argument("--config", type=Path, default=TOOL / "config.json",
                        help="the corpus config (default: %(default)s)")
    parser.add_argument("--staging", type=Path, default=None,
                        help="where the archives and the corpus live (default: "
                             "build/detector-corpus/ under the repository root)")
    parser.add_argument("--out", type=Path, default=None,
                        help="where the corpus goes (default: <staging>/corpus)")
    parser.add_argument("--repo-root", type=Path, default=REPOSITORY,
                        help="the repository the measurement records are read from "
                             "(default: %(default)s)")
    parser.add_argument(ARCHIVE_FLAGS["acapitani"], dest="acapitani_archive", type=Path,
                        default=None, help="the acapitani tar.gz, instead of downloading it")
    parser.add_argument(ARCHIVE_FLAGS["roboflow-chess-pieces"], dest="roboflow_archive",
                        type=Path, default=None,
                        help="the Roboflow COCO export zip, instead of exporting it")
    parser.add_argument("--roboflow-api-key", default=os.environ.get("ROBOFLOW_API_KEY"),
                        help="the Roboflow key (default: ROBOFLOW_API_KEY)")
    arguments = parser.parse_args(argv)

    staging = arguments.staging or arguments.repo_root / "build" / "detector-corpus"
    given = {"acapitani": arguments.acapitani_archive,
             "roboflow-chess-pieces": arguments.roboflow_archive}
    archives = {source: archive for source, archive in given.items() if archive is not None}

    try:
        summary = build_corpus(arguments.config, staging, out=arguments.out,
                               repo_root=arguments.repo_root, archives=archives,
                               roboflow_api_key=arguments.roboflow_api_key)
    except HandoffNeeded as refusal:
        print(refusal, file=sys.stderr)
        return 2
    except CorpusError as refusal:
        print(f"{refusal}\nNothing was written.", file=sys.stderr)
        return 1

    where = arguments.out or staging / "corpus"
    print(f"The corpus is at {where}")
    for split, counts in summary["splits"].items():
        print(f"  {split}: {counts['images']} photographs, {counts['boxes']} boxes")
    for source in summary["sources"]:
        print(f"  {source['id']}: {source['images']} photographs ({source['licence']})")
    if summary["excluded"]["measurement_boards"]:
        print(f"  kept out as measurement boards: "
              f"{len(summary['excluded']['measurement_boards'])}")
    print("The augmentation the training recipe applies is the config's `augmentation`.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
