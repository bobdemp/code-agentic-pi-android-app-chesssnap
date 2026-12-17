"""Shared fixtures for the detector tooling's tests.

Everything here runs on the standard library alone: no torch, no onnxruntime, no GPU, no network.
The recipe's pure seams — its config, its augmentation, the probe ladder and its decision, the
export record, the decode and placement arithmetic, the report's columns — are what the tests hold.
The committed fixture records the evaluation reads are read as they are.
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

TOOL = Path(__file__).resolve().parents[1]
REPO = TOOL.parents[1]
if str(TOOL) not in sys.path:
    sys.path.insert(0, str(TOOL))

from detector.config import load_recipe  # noqa: E402

CONFIG = TOOL / "config.json"
PROBE_RECORD = TOOL / "probe-record.json"
CORPUS_CONFIG = REPO / "tools/detector-corpus/config.json"


def recipe():
    """The committed recipe, validated."""
    return load_recipe(CONFIG)


def raw_config() -> dict:
    """The committed config as plain JSON, for a test that mutates a copy and reloads it."""
    return json.loads(CONFIG.read_text())


def write_config(directory: Path, config: dict) -> Path:
    directory.mkdir(parents=True, exist_ok=True)
    path = directory / "config.json"
    path.write_text(json.dumps(config, indent=2))
    return path


def write_json(path: Path, value: object) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=1))
    return path


def tiny_held_out_repo(directory: Path, count: int = 20) -> Path:
    """A repository holding a held-out record, its annotation, and a permission file.

    The photographs are a few bytes each: the calibration check hashes the bytes and never decodes
    an image, so a small file is a photograph as far as the tooling is concerned.
    """
    boards = []
    images = []
    for index in range(count):
        board_id = f"owner-board-{index + 1:02d}"
        name = f"photos/board-{index + 1:02d}.jpg"
        data = f"photograph number {index + 1}".encode()
        path = directory / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)
        import hashlib

        boards.append({
            "id": board_id,
            "file": name,
            "sha256": hashlib.sha256(data).hexdigest(),
            "pixels": {"width": 64, "height": 64},
        })
        images.append({"id": index + 1, "file_name": name, "width": 64, "height": 64})
    write_json(directory / "tools/owner-fixtures/held-out.json", {
        "permission": {"training": "measurement-only"},
        "boards": boards,
    })
    write_json(directory / "tools/detector-corpus/held-out-annotations.json", {
        "categories": [],
        "images": images,
        "annotations": [],
    })
    return directory


def scripted_outputs(boxes, rows) -> dict:
    """The detector's two answers as ONNX Runtime hands them back: one photo's batch of rows."""
    return {"dets": [boxes], "labels": [rows]}


def quiet_row() -> list[float]:
    """A logit row that scores every class far below any floor."""
    return [-8.0] * 13
