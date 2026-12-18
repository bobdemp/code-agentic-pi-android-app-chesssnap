"""The training recipe: the corpus's augmentation as RF-DETR reads it, and what a run records.

The corpus builder (#64) records the seven augmentations the recipe must apply in
`tools/detector-corpus/config.json`. This module reads them from there — the data and the recipe
agree by construction, with one source — and states them in the form RF-DETR's `aug_config` takes: a
dict of `{TransformName: params}`, which is what `TrainConfig.aug_config` declares. Two of the seven
are both a `RandomBrightnessContrast` (brightness only, contrast only), and a dict keyed by transform
name cannot hold one twice, so those go inside an Albumentations `Sequential` container at `p` 1.0:
each keeps its own probability and its place in the order, and RF-DETR builds the container
recursively.

`train_kwargs` is the whole of what `RFDETRNano.train(**kwargs)` is handed, and `run_record` is the
whole of what a run must state afterwards: VRAM, training time, mAP and the fixture report in its own
columns. A record missing any of them is refused rather than kept as a run that cannot be compared
with today's classifier rows.
"""
from __future__ import annotations

import math
from collections.abc import Mapping
from pathlib import Path
from typing import Any

from .config import FIXTURE_COLUMNS, RUN_METRICS, Recipe
from .errors import RecipeError
from .records import read_json_object

#: The seven augmentations the corpus config must name, and how each reads off its own transform.
AUGMENTATIONS = ("light", "contrast", "shadow", "blur", "jpeg", "perspective", "scale")


def corpus_classes(corpus_config: Path) -> tuple[str, ...]:
    """The twelve classes the corpus `corpus_config` was built with, in its own order."""
    raw = read_json_object(corpus_config, "corpus config")
    classes = raw.get("classes")
    if not isinstance(classes, list) or not all(isinstance(name, str) for name in classes):
        raise RecipeError(f"{corpus_config}: classes must be a list of the twelve piece names")
    return tuple(classes)


#: RF-DETR's `amp_dtype` for the recipe's own precision names: `fp32` is no autocast at all.
AMP_DTYPES: dict[str, str | None] = {"fp32": None, "fp16": "fp16", "bf16": "bf16", "auto": "auto"}

#: The Albumentations container a repeated transform name is grouped under, at full probability so
#: each nested transform keeps its own `p` (#67: RF-DETR's `aug_config` is keyed by transform name).
SEQUENTIAL = "Sequential"


def corpus_augmentation(corpus_config: Path) -> dict[str, dict[str, Any]]:
    """The corpus config's seven augmentations, in RF-DETR's `aug_config` dict form.

    Every entry names the transform and carries the config's own parameters, probability included, so
    the recipe applies exactly what the corpus README records and nothing is invented here. A
    transform the config names twice — `light` and `contrast` are both a `RandomBrightnessContrast` —
    is grouped under a `Sequential` container in the position of its first entry rather than
    overwriting the first with the second.
    """
    raw = read_json_object(corpus_config, "corpus config")
    augmentation = raw.get("augmentation")
    if not isinstance(augmentation, dict):
        raise RecipeError(f"{corpus_config}: augmentation must be an object")
    missing = [name for name in AUGMENTATIONS if name not in augmentation]
    if missing:
        raise RecipeError(
            f"{corpus_config}: augmentation is missing {missing}; the corpus records all seven of "
            f"{list(AUGMENTATIONS)}")
    entries: list[tuple[str, dict[str, Any]]] = []
    for name in AUGMENTATIONS:
        entry = augmentation[name]
        if not isinstance(entry, dict):
            raise RecipeError(f"{corpus_config}: augmentation.{name} must be an object")
        transform = entry.get("transform")
        params = entry.get("params")
        if not isinstance(transform, str) or not transform:
            raise RecipeError(f"{corpus_config}: augmentation.{name} must name its transform")
        if not isinstance(params, dict):
            raise RecipeError(f"{corpus_config}: augmentation.{name}.params must be an object")
        entries.append((transform, dict(params)))

    grouped: dict[str, list[dict[str, Any]]] = {}
    for transform, params in entries:
        grouped.setdefault(transform, []).append(params)
    config: dict[str, dict[str, Any]] = {}
    repeated: list[dict[str, dict[str, Any]]] | None = None
    for transform, named_params in grouped.items():
        if len(named_params) == 1:
            config[transform] = named_params[0]
            continue
        if repeated is None:
            repeated = []
            config[SEQUENTIAL] = {"transforms": repeated, "p": 1.0}
        repeated.extend({transform: params} for params in named_params)
    return config


def model_kwargs(recipe: Recipe, size_name: str) -> dict[str, Any]:
    """How the RF-DETR model for [size_name] is built, before any pretrained weight is loaded."""
    size = recipe.size(size_name)
    return {
        "num_classes": len(recipe.classes),
        "resolution": size.resolution,
        "gradient_checkpointing": recipe.training.gradient_checkpointing,
    }


def model_class(recipe: Recipe, size_name: str):
    """The RF-DETR class the recipe names for [size_name], imported only when a model is built."""
    import rfdetr

    python_class = recipe.size(size_name).python_class
    model = getattr(rfdetr, python_class, None)
    if model is None:
        raise RecipeError(
            f"the recipe names {python_class} for {size_name}, which rfdetr does not provide; "
            f"the recipe's size classes and the pinned {recipe.model_code} have drifted apart")
    return model


def grad_accum_steps(recipe: Recipe, batch_size: int | str) -> int:
    """The accumulation that reaches the recipe's effective batch at [batch_size].

    A micro-batch the probe settled on is a memory answer, not a batch-size choice: the recipe fixes
    the effective batch, so the remainder is reached by accumulating gradients over that many
    micro-batches, as RF-DETR's own `recommend_grad_accum_steps` does. The config's own
    `grad_accum_steps` stands while the batch is `auto`, where RF-DETR derives both numbers.
    """
    if not isinstance(batch_size, int):
        return recipe.training.grad_accum_steps
    return max(1, math.ceil(recipe.training.auto_batch_target_effective / batch_size))


def train_kwargs(
    recipe: Recipe,
    size_name: str,
    dataset_dir: Path | None = None,
    augmentation: Mapping[str, dict[str, Any]] | None = None,
    batch_size: int | str | None = None,
) -> dict[str, Any]:
    """The keyword arguments `RFDETRSmall`/`RFDETRNano`'s `.train()` is handed for [size_name].

    [batch_size] overrides the config's batch size with the batch the probe settled on, which is the
    number the runbook's probe measured to fit the owner's GPU; the gradient accumulation that
    reaches the recipe's effective batch follows from it.
    """
    recipe.size(size_name)  # refuses a size the recipe does not have
    training = recipe.training
    directory = Path(dataset_dir or training.corpus_dir)
    aug_config = dict(augmentation) if augmentation is not None else None
    resolved_batch = training.batch_size if batch_size is None else batch_size
    return {
        "dataset_file": training.dataset_file,
        "dataset_dir": str(directory),
        "epochs": training.epochs,
        "lr": training.lr,
        "lr_encoder": training.lr_encoder,
        "weight_decay": training.weight_decay,
        "batch_size": resolved_batch,
        "grad_accum_steps": grad_accum_steps(recipe, resolved_batch),
        "auto_batch_target_effective": training.auto_batch_target_effective,
        "auto_batch_max_targets_per_image": recipe.probe.max_targets_per_image,
        "use_ema": training.use_ema,
        "multi_scale": training.multi_scale,
        "amp_dtype": AMP_DTYPES[training.amp_dtype],
        "augmentation_backend": training.augmentation_backend,
        "aug_config": aug_config,
        "class_names": list(recipe.classes),
        "output_dir": str(training.output_dir),
        "num_workers": 2,
        "tensorboard": False,
        "wandb": False,
        "mlflow": False,
        "clearml": False,
    }


def export_record(
    recipe: Recipe,
    size_name: str,
    fp32_file: str,
    fp32_sha256: str,
    fp32_bytes: int,
    int8_file: str,
    int8_sha256: str,
    int8_bytes: int,
    score_floor: float,
    calibrated_on: list[dict[str, str]],
    input_name: str,
    input_shape: list[int],
    outputs: Mapping[str, str],
) -> dict[str, Any]:
    """What an export records, and what the evaluation reads its score floor and layout from."""
    size = recipe.size(size_name)
    record = {
        "model": {
            "name": size.name,
            "resolution": size.resolution,
            "family": recipe.model_family,
            "licence": recipe.model_licence,
            "code": recipe.model_code,
        },
        "classes": list(recipe.classes),
        "background_slot": recipe.background_slot,
        "fp32": {"file": fp32_file, "sha256": fp32_sha256, "bytes": fp32_bytes},
        "int8": {"file": int8_file, "sha256": int8_sha256, "bytes": int8_bytes},
        "quantization": recipe.export.quantization,
        "opset": recipe.export.opset,
        "score_floor": score_floor,
        "calibrated_on": calibrated_on,
        "input": {"name": input_name, "shape": list(input_shape)},
        "outputs": dict(outputs),
    }
    validate_export_record(recipe, record)
    return record


def validate_export_record(recipe: Recipe, record: Mapping[str, Any]) -> None:
    """Refuse an export record that does not say what the app ships and what it came from."""
    where = "the export record"
    if record.get("classes") != list(recipe.classes):
        raise RecipeError(f"{where}: classes are not the twelve in the app's slot order")
    if record.get("background_slot") != recipe.background_slot:
        raise RecipeError(f"{where}: background_slot must be {recipe.background_slot}")
    fp32 = record.get("fp32")
    if not isinstance(fp32, dict) or not _is_sha256(fp32.get("sha256")):
        raise RecipeError(
            f"{where}: int8 must record the FP32 graph it came from, with its SHA-256; "
            f"the record has {fp32!r}")
    if not isinstance(fp32.get("file"), str) or not fp32["file"]:
        raise RecipeError(f"{where}: the recorded FP32 graph needs its file name")
    int8 = record.get("int8")
    if not isinstance(int8, dict) or not _is_sha256(int8.get("sha256")):
        raise RecipeError(f"{where}: the int8 graph needs its SHA-256")
    bytes_of_int8 = int8.get("bytes")
    if not isinstance(bytes_of_int8, int) or isinstance(bytes_of_int8, bool) or bytes_of_int8 <= 0:
        raise RecipeError(f"{where}: the int8 graph needs a positive byte size")
    if bytes_of_int8 > recipe.export.max_bytes:
        raise RecipeError(
            f"{where}: the int8 graph is {bytes_of_int8} bytes, over the {recipe.export.max_bytes} "
            f"byte budget the recipe states")
    floor = record.get("score_floor")
    if not isinstance(floor, (int, float)) or isinstance(floor, bool) or not 0 < floor < 1:
        raise RecipeError(
            f"{where}: score_floor must be the threshold tuned on the validation split, a score "
            f"between 0 and 1, was {floor!r}")
    calibrated = record.get("calibrated_on")
    expected = recipe.export.calibration.count
    if not isinstance(calibrated, list) or len(calibrated) != expected:
        raise RecipeError(
            f"{where}: calibration must name the {expected} held-out deployment-domain photographs "
            f"the int8 graph was calibrated on, has {calibrated!r}")
    for entry in calibrated:
        if not isinstance(entry, dict) or not isinstance(entry.get("board"), str) \
                or not _is_sha256(entry.get("sha256")):
            raise RecipeError(
                f"{where}: each calibration photograph needs its board id and SHA-256, was {entry!r}")
    outputs = record.get("outputs")
    if not isinstance(outputs, Mapping) or set(outputs) != {"dets", "labels"}:
        raise RecipeError(
            f"{where}: the exported graph's outputs must be dets and labels, was {outputs!r}")
    shape = record.get("input", {}).get("shape") if isinstance(record.get("input"), Mapping) else None
    size = recipe.size(record["model"]["name"]) if isinstance(record.get("model"), Mapping) \
        and record["model"].get("name") in {s.name for s in recipe.sizes} else None
    if size is None:
        raise RecipeError(f"{where}: the export must name one of the recipe's RF-DETR sizes")
    if shape != [1, 3, size.resolution, size.resolution]:
        raise RecipeError(
            f"{where}: the detector input is one photo of three channels at "
            f"{size.resolution}x{size.resolution}, was {shape!r}")


def run_record(
    recipe: Recipe,
    size_name: str,
    on_device: str,
    epochs: int,
    batch_size: int,
    grad_accum_steps: int,
    vram_bytes: int,
    train_seconds: float,
    finished_at: str,
    validation: Mapping[str, float],
    export: Mapping[str, Any] | None,
    fixture_report_path: str,
    fixture_rows: list[dict[str, Any]],
) -> dict[str, Any]:
    """What a training run records: VRAM, training time, mAP and the fixture report's own columns."""
    size = recipe.size(size_name)
    record = {
        "model": {
            "name": size.name,
            "resolution": size.resolution,
            "family": recipe.model_family,
            "licence": recipe.model_licence,
            "code": recipe.model_code,
        },
        "classes": list(recipe.classes),
        "on_device": on_device,
        "epochs": epochs,
        "batch_size": batch_size,
        "grad_accum_steps": grad_accum_steps,
        "gradient_checkpointing": recipe.training.gradient_checkpointing,
        "vram_bytes": vram_bytes,
        "train_seconds": train_seconds,
        "finished_at": finished_at,
        "validation": dict(validation),
        "export": dict(export) if export is not None else None,
        "fixture_report": {"report": fixture_report_path, "rows": fixture_rows},
    }
    validate_run_record(recipe, record)
    return record


def validate_run_record(recipe: Recipe, record: Mapping[str, Any]) -> None:
    """Refuse a run record that is missing a metric the spec names or contradicts the recipe."""
    where = "the run record"
    if record.get("classes") != list(recipe.classes):
        raise RecipeError(f"{where}: classes are not the twelve in the app's slot order")
    model = record.get("model")
    if not isinstance(model, Mapping) or model.get("name") not in {s.name for s in recipe.sizes}:
        raise RecipeError(f"{where}: the run must name one of the recipe's RF-DETR sizes")
    for metric in RUN_METRICS:
        value = _metric(record, metric)
        if value is None:
            raise RecipeError(f"{where}: a run records {metric}, and this one does not")
        if metric in ("mAP_50_95", "mAP_50"):
            if not 0 <= value <= 1:
                raise RecipeError(f"{where}: {metric} is a COCO mAP, between 0 and 1, was {value}")
        elif value <= 0:
            raise RecipeError(f"{where}: {metric} is a positive number, was {value}")
    if not isinstance(record.get("epochs"), int) or record["epochs"] < 1:
        raise RecipeError(f"{where}: epochs must be at least 1")
    if not isinstance(record.get("batch_size"), int) or record["batch_size"] < 1:
        raise RecipeError(f"{where}: batch_size is the batch the run used, at least 1")
    if not isinstance(record.get("on_device"), str) or not record["on_device"].strip():
        raise RecipeError(f"{where}: the run names the GPU it ran on")
    report = record.get("fixture_report")
    if not isinstance(report, Mapping) or not isinstance(report.get("report"), str):
        raise RecipeError(f"{where}: the run keeps the fixture report it measured")
    rows = report.get("rows")
    if not isinstance(rows, list) or not rows:
        raise RecipeError(f"{where}: the fixture report holds the detector's rows, in its own columns")
    for row in rows:
        if not isinstance(row, Mapping):
            raise RecipeError(f"{where}: each fixture row names its board and columns")
        if not isinstance(row.get("board"), str) or not row["board"]:
            raise RecipeError(f"{where}: each fixture row names its board")
        # The Pieces and Empty cells are `n/m (pct%)`, so a row states both totals the cells need.
        required = (*FIXTURE_COLUMNS, "pieces_total", "empty_total")
        missing = [column for column in required if column not in row]
        if missing:
            raise RecipeError(
                f"{where}: fixture row {row.get('board')!r} is missing the report's own columns "
                f"{missing}")
    export = record.get("export")
    if export is not None:
        validate_export_record(recipe, export)


def _metric(record: Mapping[str, Any], metric: str) -> float | int | None:
    """[metric] as the record states it: at the top for VRAM and time, under validation for mAP."""
    if metric in ("mAP_50_95", "mAP_50"):
        validation = record.get("validation")
        if not isinstance(validation, Mapping):
            return None
        value = validation.get(metric)
    else:
        value = record.get(metric)
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        return None
    return value


def _is_sha256(value: Any) -> bool:
    return isinstance(value, str) and len(value) == 64 and all(c in "0123456789abcdef" for c in value)
