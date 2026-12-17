"""Exporting the trained detector: an int8 ONNX graph from a recorded FP32 source graph.

The app ships an int8 ONNX file, and the spec is exact about where it comes from: the FP32 graph is
recorded as its source, and the int8 quantisation is calibrated on held-out deployment-domain
photographs — the owner's twenty held out photographs, the corpus's measurement split, which are
never trained on and never tuned on. A calibration set that was in training, or a graph whose FP32
source is unrecorded, is refused here rather than discovered when the shipped file reads poorly.

The heavy half ([export_checkpoint]) is RF-DETR's own ONNX export with static int8 quantisation:
its MatMul-only QDQ policy, its activation ranges from the calibration photographs, and the FP32
`{stem}.onnx` written beside the int8 `{stem}_int8.onnx` it is derived from. [calibration_photographs]
and the record's checks are pure and tested without torch or onnxruntime.
"""
from __future__ import annotations

import hashlib
import json
import shutil
from collections.abc import Mapping, Sequence
from pathlib import Path
from typing import Any

from .config import Recipe
from .errors import RecipeError
from .recipe import export_record, validate_export_record
from .records import read_json_object

#: The two output names the graph must answer with: the boxes and the class logits (PieceDetector.kt).
REQUIRED_OUTPUTS = {"dets", "labels"}


def calibration_photographs(recipe: Recipe, repo: Path) -> list[dict[str, str]]:
    """The held-out deployment-domain photographs the int8 graph is calibrated on.

    They are the twenty the corpus's measurement split stages: the owner's own boards, supplied under
    the written `measurement-only` permission recorded in `tools/owner-fixtures/permission.md`. Each
    is pinned by the bytes the held-out record states, and any photograph that was not held out — or
    that is also a training photograph — is refused.
    """
    repo = Path(repo)
    calibration = recipe.export.calibration
    record = read_json_object(repo / calibration.record, "held-out record")
    permission = record.get("permission")
    if not isinstance(permission, Mapping) or permission.get("training") != "measurement-only":
        raise RecipeError(
            f"{repo / calibration.record}: the calibration photographs must be held-out and "
            f"measurement-only; the record states {permission!r}")
    boards = record.get("boards")
    if not isinstance(boards, list) or len(boards) != calibration.count:
        raise RecipeError(
            f"{repo / calibration.record}: the calibration set is the {calibration.count} held-out "
            f"photographs, the record holds "
            f"{len(boards) if isinstance(boards, list) else boards!r}")
    annotation = read_json_object(repo / calibration.annotation, "held-out annotation")
    annotated = {entry.get("file_name") for entry in annotation.get("images", [])}
    staged_train = _training_filenames(repo, recipe)

    photographs: list[dict[str, str]] = []
    seen: set[str] = set()
    for board in boards:
        board_id = str(board["id"])
        path = repo / board["file"]
        try:
            data = path.read_bytes()
        except OSError as error:
            raise RecipeError(
                f"{path}: cannot read the calibration photograph {board_id}: {error}") from error
        digest = hashlib.sha256(data).hexdigest()
        if digest != board.get("sha256"):
            raise RecipeError(
                f"{path}: the photograph is not the bytes the held-out record pinned "
                f"({digest} != {board.get('sha256')})")
        if board["file"] not in annotated:
            raise RecipeError(
                f"{repo / calibration.annotation}: no annotation for {board_id} ({board['file']}); "
                f"the calibration set is the measurement split")
        if Path(board["file"]).name in staged_train:
            raise RecipeError(
                f"{board['file']}: a calibration photograph is also a training photograph; the "
                f"int8 graph is calibrated on held-out deployment-domain photos only")
        if board_id in seen:
            raise RecipeError(f"{repo / calibration.record}: {board_id} is recorded twice")
        seen.add(board_id)
        photographs.append({"board": board_id, "file": board["file"], "sha256": digest})
    return photographs


def _training_filenames(repo: Path, recipe: Recipe) -> set[str]:
    """The file names in a staged corpus's training splits, if a corpus has been built."""
    corpus = repo / recipe.training.corpus_dir
    names: set[str] = set()
    for split in ("train", "valid"):
        directory = corpus / split
        if directory.is_dir():
            names.update(entry.name for entry in directory.iterdir() if entry.is_file())
    return names


def stage_calibration_photographs(
    recipe: Recipe,
    repo: Path,
    staging: Path,
) -> list[dict[str, str]]:
    """Copy the held-out calibration photographs into [staging] and return their record."""
    photographs = calibration_photographs(recipe, repo)
    staging = Path(staging)
    staging.mkdir(parents=True, exist_ok=True)
    for entry in photographs:
        suffix = Path(entry["file"]).suffix or ".jpg"
        destination = staging / f"{entry['board']}{suffix}"
        shutil.copyfile(Path(repo) / entry["file"], destination)
    return photographs


def export_to_onnx(
    recipe: Recipe,
    size_name: str,
    checkpoint: Path,
    out_dir: Path,
    calibration_dir: Path,
) -> dict[str, Any]:
    """Export the trained checkpoint to int8 ONNX, with the FP32 graph written beside it.

    RF-DETR's own ONNX export writes the FP32 graph `{stem}.onnx` and the static int8 graph
    `{stem}_int8.onnx` derived from it, with activation ranges from [calibration_dir].
    """
    import onnx
    import rfdetr

    checkpoint = Path(checkpoint)
    if not checkpoint.is_file():
        raise RecipeError(f"{checkpoint}: no trained checkpoint to export; the run is issue #67")
    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    stem = f"detector-{size_name}"

    model = rfdetr.from_checkpoint(checkpoint)
    model.export(
        output_dir=str(out_dir),
        format="onnx",
        quantization=recipe.export.quantization,
        calibration_data=str(calibration_dir),
        max_images=recipe.export.calibration.count,
        opset_version=recipe.export.opset,
        batch_size=1,
        output_name=stem,
    )
    fp32_path = out_dir / f"{stem}.onnx"
    int8_path = out_dir / f"{stem}_int8.onnx"
    for path in (fp32_path, int8_path):
        if not path.is_file():
            raise RecipeError(f"{out_dir}: RF-DETR's export wrote no {path.name}")

    graph = onnx.load(str(int8_path))
    inputs = list(graph.graph.input)
    if len(inputs) != 1:
        raise RecipeError(f"{int8_path}: a detector graph has one input, has {len(inputs)}")
    input_name = inputs[0].name
    shape = [dim.dim_value for dim in inputs[0].type.tensor_type.shape.dim]
    outputs = [node.name for node in graph.graph.output]
    missing = sorted(REQUIRED_OUTPUTS - set(outputs))
    if missing:
        raise RecipeError(f"{int8_path}: the graph answers {outputs}, which is missing {missing}")
    return {
        "fp32_path": fp32_path,
        "int8_path": int8_path,
        "fp32_sha256": _sha256(fp32_path),
        "fp32_bytes": fp32_path.stat().st_size,
        "int8_sha256": _sha256(int8_path),
        "int8_bytes": int8_path.stat().st_size,
        "input_name": input_name,
        "input_shape": shape,
        "outputs": {name: name for name in outputs if name in REQUIRED_OUTPUTS},
    }


def write_export_record(
    recipe: Recipe,
    size_name: str,
    out_dir: Path,
    exported: Mapping[str, Any],
    calibrated_on: Sequence[Mapping[str, str]],
    score_floor: float,
) -> dict[str, Any]:
    """Write `export.json` beside the graphs: what shipped and the FP32 graph it came from."""
    out_dir = Path(out_dir)
    record = export_record(
        recipe,
        size_name,
        fp32_file=Path(exported["fp32_path"]).name,
        fp32_sha256=exported["fp32_sha256"],
        fp32_bytes=exported["fp32_bytes"],
        int8_file=Path(exported["int8_path"]).name,
        int8_sha256=exported["int8_sha256"],
        int8_bytes=exported["int8_bytes"],
        score_floor=score_floor,
        calibrated_on=list(calibrated_on),
        input_name=exported["input_name"],
        input_shape=exported["input_shape"],
        outputs=exported["outputs"],
    )
    (out_dir / "export.json").write_text(json.dumps(record, indent=2) + "\n")
    return record


def verify_graph(path: Path, record: Mapping[str, Any]) -> None:
    """Refuse an exported graph that is not the one [record] pins, by its bytes.

    The evaluation's report names the SHA-256 of the graph it replayed; hashing the file here is
    what makes that name true rather than the export record's claim about some other file.
    """
    path = Path(path)
    if not path.is_file():
        raise RecipeError(f"{path}: no exported graph to replay")
    expected = record.get("int8", {})
    if path.name != expected.get("file"):
        raise RecipeError(
            f"{path}: the export record names {expected.get('file')}, not this file")
    try:
        digest = _sha256(path)
    except OSError as error:
        raise RecipeError(f"{path}: cannot read the exported graph: {error}") from error
    if digest != expected.get("sha256"):
        raise RecipeError(
            f"{path}: the file is not the graph the export record pinned "
            f"({digest} != {expected.get('sha256')})")


def load_export_record(recipe: Recipe, path: Path) -> dict[str, Any]:
    """The export record the evaluation reads its score floor and layout from."""
    path = Path(path)
    record = read_json_object(path, "export record")
    validate_export_record(recipe, record)
    return record


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()
