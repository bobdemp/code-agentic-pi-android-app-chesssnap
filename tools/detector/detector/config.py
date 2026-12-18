"""The detector's training recipe as config: the twelve classes, the sizes, the probe and the record.

Everything the recipe commits lives in `tools/detector/config.json`, beside the code that reads it.
Anything the tooling cannot act on is refused here, with the config path and the field named, before
a GPU or a photograph is touched:

* the class slots are **exactly** the twelve pieces, in the order the app's detector names them
  (`DetectorClasses.PIECES` in `PieceDetector.kt`), because a detector trained with the pieces in
  another order names every piece wrongly and looks confident while doing it;
* the training code is RF-DETR, Apache-2.0, and the config names no Ultralytics or YOLO code, weight
  or framework anywhere — ADR-0015 rules every one of them out;
* the sizes are the ones the spec names: RF-DETR Small at 512x512 as the target, RF-DETR Nano at
  384x384 as the fallback if the owner's 4 GB GPU cannot fine-tune Small;
* the metrics a run records are the ones the spec names: VRAM, training time, mAP, and the fixture
  report's own seven columns;
* the export is int8 ONNX calibrated on the held-out deployment-domain photographs, within the
  shipped-size budget.
"""
from __future__ import annotations

import json
from dataclasses import dataclass
from pathlib import Path
from collections.abc import Mapping
from typing import Any

from .errors import RecipeError

#: The twelve pieces, in the order the detector's class slots name them.
#:
#: This is `DetectorClasses.PIECES` in `PieceDetector.kt` and the corpus's `classes` in
#: `tools/detector-corpus/config.json`, in the same order: slot 0 is White's pawn and slot 11 Black's
#: king. The corpus's COCO categories number 0..11 in this order, so a category id *is* a slot.
CLASSES: tuple[str, ...] = (
    "white-pawn", "white-knight", "white-bishop", "white-rook", "white-queen", "white-king",
    "black-pawn", "black-knight", "black-bishop", "black-rook", "black-queen", "black-king",
)

#: The one slot RF-DETR allocates beyond the classes: no object. A detection is never named it.
BACKGROUND_SLOT = len(CLASSES)

#: How many values one query's logits carry: the twelve pieces and the background.
SLOT_COUNT = BACKGROUND_SLOT + 1

#: The metrics a run records, by the names the run record states them.
RUN_METRICS: tuple[str, ...] = ("vram_bytes", "train_seconds", "mAP_50_95", "mAP_50")

#: The fixture report's own columns, by the names `AccuracyReport.kt` states them.
FIXTURE_COLUMNS: tuple[str, ...] = (
    "squares_right", "pieces_right", "empty_right", "unclear", "wrong_squares",
    "exactly_right", "millis",
)

#: The shipped int8 detector's size budget (#62): at most about 40 MB.
MAX_SHIPPED_BYTES = 40_000_000

#: The sizes the spec names, in the order they are preferred: Small at 512, then Nano at 384.
PREFERRED_SIZES: tuple[tuple[str, int], ...] = (("small", 512), ("nano", 384))

#: The block size RF-DETR's Nano and Small backbones divide their input by: patch 16 x windows 2.
RESOLUTION_STEP = 32

#: Names that would put AGPL-3.0 or a YOLO-derived weight into the recipe. None may appear.
FORBIDDEN_CODE = ("ultralytics", "yolo")

#: The precisions the recipe may train in, and the autocast dtype RF-DETR is handed for each:
#: `fp32` is no autocast at all (`amp_dtype=None`). The owner's GTX 1650 Ti has no tensor cores, and
#: autocast fp16 measured 3.6x slower there (#67).
AMP_DTYPES: dict[str, str | None] = {"fp32": None, "fp16": "fp16", "bf16": "bf16", "auto": "auto"}


@dataclass(frozen=True)
class ModelSize:
    """One RF-DETR size the recipe may train: its name, the class that builds it and its square input."""

    name: str
    python_class: str
    resolution: int


@dataclass(frozen=True)
class Probe:
    """The memory probe the runbook runs first on the owner's 4 GB GPU."""

    vram_bytes: int
    gradient_checkpointing: bool
    safety_margin: float
    max_micro_batch: int
    max_targets_per_image: int
    fallback: str


@dataclass(frozen=True)
class Training:
    """The fine-tune's hyperparameters, its corpus and where its run output belongs."""

    corpus_config: str
    corpus_dir: str
    dataset_file: str
    epochs: int
    lr: float
    lr_encoder: float
    weight_decay: float
    batch_size: int | str
    grad_accum_steps: int
    auto_batch_target_effective: int
    gradient_checkpointing: bool
    use_ema: bool
    multi_scale: str
    amp_dtype: str
    augmentation_backend: str
    output_dir: str


@dataclass(frozen=True)
class Calibration:
    """The held-out photographs the int8 graph is calibrated on: never trained on, deployment domain."""

    split: str
    record: str
    annotation: str
    count: int


@dataclass(frozen=True)
class Export:
    """The export the app ships: int8 ONNX, from a recorded FP32 graph, within the size budget."""

    format: str
    opset: int
    quantization: str
    max_bytes: int
    calibration: Calibration


@dataclass(frozen=True)
class Evaluation:
    """The evaluation's own knobs: the candidate thresholds the validation split tunes over."""

    thresholds: tuple[float, ...]


@dataclass(frozen=True)
class Recipe:
    """The whole recipe, as `config.json` states it."""

    classes: tuple[str, ...]
    background_slot: int
    model_family: str
    model_code: str
    model_licence: str
    model_source: str
    sizes: tuple[ModelSize, ...]
    probe: Probe
    training: Training
    run_metrics: tuple[str, ...]
    fixture_columns: tuple[str, ...]
    export: Export
    evaluation: Evaluation

    def size(self, name: str) -> ModelSize:
        """The size [name] (`small` or `nano`), or a refusal naming the sizes the recipe has."""
        for size in self.sizes:
            if size.name == name:
                return size
        known = ", ".join(size.name for size in self.sizes)
        raise RecipeError(f"the recipe has no size {name!r}; it has {known}")


def load_recipe(path: Path) -> Recipe:
    """The recipe `path` states, validated, or a [RecipeError] saying what it cannot accept."""
    path = Path(path)
    try:
        text = path.read_text()
    except OSError as error:
        raise RecipeError(f"{path}: cannot read the recipe: {error}") from error
    where = str(path)
    # The whole file is scanned, not only the fields the recipe reads: a framework, a tool or a
    # weight named anywhere in the config is AGPL-3.0 or derived from it, and ADR-0015 rules it out.
    _refuse_agpl(where, text)
    try:
        raw = json.loads(text)
    except json.JSONDecodeError as error:
        raise RecipeError(f"{path}: the recipe is not JSON: {error}") from error
    if not isinstance(raw, dict):
        raise RecipeError(f"{path}: the recipe must be a JSON object")

    classes = _classes(raw, where)
    background = raw.get("background_slot")
    if background != len(classes):
        raise RecipeError(
            f"{where}: background_slot must be {len(classes)}, the slot after the twelve pieces, "
            f"was {background!r}")
    model = _object(raw, "model", where)
    family = _text(model, "family", "model", where)
    if family != "RF-DETR":
        raise RecipeError(
            f"{where}: model.family must be RF-DETR, the Apache-2.0 detector this recipe trains, "
            f"was {family!r}")
    code = _text(model, "code", "model", where)
    licence = _text(model, "licence", "model", where)
    source = _text(model, "source", "model", where)
    if licence != "Apache-2.0":
        raise RecipeError(f"{where}: model.licence must be Apache-2.0, was {licence!r}")
    sizes = _sizes(model, where)

    probe = _probe(raw, where)
    training = _training(raw, where)
    run_metrics, fixture_columns = _metrics(raw, where)
    export = _export(raw, where)
    evaluation = _evaluation(raw, where)
    return Recipe(
        classes=classes, background_slot=background, model_family=family, model_code=code,
        model_licence=licence, model_source=source, sizes=sizes, probe=probe, training=training,
        run_metrics=run_metrics, fixture_columns=fixture_columns, export=export,
        evaluation=evaluation,
    )


def _refuse_agpl(where: str, *names: str) -> None:
    for name in names:
        lowered = name.lower()
        for forbidden in FORBIDDEN_CODE:
            if forbidden in lowered:
                raise RecipeError(
                    f"{where}: {name!r} names {forbidden}, which is AGPL-3.0 or derived from it; "
                    f"ADR-0015 permits no Ultralytics or YOLO code, weight or framework")


def _classes(raw: Mapping[str, Any], where: str) -> tuple[str, ...]:
    classes = raw.get("classes")
    if not isinstance(classes, list) or not all(isinstance(name, str) for name in classes):
        raise RecipeError(f"{where}: classes must be a list of the twelve piece names")
    if len(set(classes)) != len(classes):
        duplicates = sorted({name for name in classes if classes.count(name) > 1})
        raise RecipeError(f"{where}: classes names {duplicates} more than once")
    if tuple(classes) != CLASSES:
        unknown = sorted(set(classes) - set(CLASSES))
        missing = sorted(set(CLASSES) - set(classes))
        detail = f"unknown {unknown}, missing {missing}" if unknown or missing else "another order"
        raise RecipeError(
            f"{where}: classes must be the twelve pieces in the app's slot order "
            f"({', '.join(CLASSES)}); the recipe has {detail}")
    return tuple(classes)


def _sizes(model: Mapping[str, Any], where: str) -> tuple[ModelSize, ...]:
    entries = model.get("sizes")
    if not isinstance(entries, list) or not entries:
        raise RecipeError(f"{where}: model.sizes must be a non-empty list")
    sizes = []
    seen: set[str] = set()
    for entry in entries:
        if not isinstance(entry, dict):
            raise RecipeError(f"{where}: each model size must be an object")
        name = _text(entry, "name", "model.sizes", where)
        python_class = _text(entry, "class", f"model.sizes[{name}]", where)
        if not python_class.startswith("RFDETR"):
            raise RecipeError(
                f"{where}: model.sizes[{name}].class must be an RF-DETR class, was {python_class!r}")
        resolution = entry.get("resolution")
        if not isinstance(resolution, int) or isinstance(resolution, bool) or resolution <= 0:
            raise RecipeError(f"{where}: model.sizes[{name}].resolution must be a positive integer")
        if resolution % RESOLUTION_STEP != 0:
            raise RecipeError(
                f"{where}: model.sizes[{name}].resolution is {resolution}, and RF-DETR Nano and Small "
                f"need a multiple of {RESOLUTION_STEP} (patch 16 x windows 2)")
        if name in seen:
            raise RecipeError(f"{where}: two model sizes are named {name}")
        seen.add(name)
        sizes.append(ModelSize(name=name, python_class=python_class, resolution=resolution))
    ordered = tuple((size.name, size.resolution) for size in sizes)
    if ordered != PREFERRED_SIZES:
        raise RecipeError(
            f"{where}: model.sizes must be RF-DETR Small at 512 then Nano at 384 — the target and "
            f"the fallback the spec names — was {list(ordered)}")
    return tuple(sizes)


def _probe(raw: Mapping[str, Any], where: str) -> Probe:
    probe = _object(raw, "probe", where)
    vram = probe.get("vram_bytes")
    if not isinstance(vram, int) or isinstance(vram, bool) or vram <= 0:
        raise RecipeError(f"{where}: probe.vram_bytes must be a positive number of bytes")
    checkpointing = probe.get("gradient_checkpointing")
    if not isinstance(checkpointing, bool):
        raise RecipeError(f"{where}: probe.gradient_checkpointing must be true or false")
    margin = probe.get("safety_margin")
    if not isinstance(margin, (int, float)) or isinstance(margin, bool) or not 0 < margin <= 1:
        raise RecipeError(f"{where}: probe.safety_margin must be a fraction in (0, 1]")
    batch = probe.get("max_micro_batch")
    if not isinstance(batch, int) or isinstance(batch, bool) or batch < 1:
        raise RecipeError(f"{where}: probe.max_micro_batch must be at least 1")
    targets = probe.get("max_targets_per_image")
    if not isinstance(targets, int) or isinstance(targets, bool) or targets < 1:
        raise RecipeError(f"{where}: probe.max_targets_per_image must be at least 1")
    fallback = _text(probe, "fallback", "probe", where)
    if "larger" not in fallback.lower() or "gpu" not in fallback.lower():
        raise RecipeError(
            f"{where}: probe.fallback must say that a larger or cloud GPU is the answer when "
            f"neither size fits — not a change of approach")
    return Probe(
        vram_bytes=vram, gradient_checkpointing=checkpointing, safety_margin=float(margin),
        max_micro_batch=batch, max_targets_per_image=targets, fallback=fallback)


def _training(raw: Mapping[str, Any], where: str) -> Training:
    training = _object(raw, "training", where)
    corpus_config = _text(training, "corpus_config", "training", where)
    corpus_dir = _text(training, "corpus_dir", "training", where)
    dataset_file = _text(training, "dataset_file", "training", where)
    # The corpus builder writes the Roboflow COCO layout (train/, valid/,
    # _annotations.coco.json), which is the layout RF-DETR's `roboflow` builder reads; its `coco`
    # builder wants the 2017 tree (train2017/, annotations/instances_train2017.json) (#67).
    if dataset_file != "roboflow":
        raise RecipeError(
            f"{where}: training.dataset_file must be roboflow, the layout the corpus builder "
            f"writes, was {dataset_file!r}")
    epochs = training.get("epochs")
    if not isinstance(epochs, int) or isinstance(epochs, bool) or epochs < 1:
        raise RecipeError(f"{where}: training.epochs must be at least 1")
    lr = _positive(training, "lr", "training", where)
    lr_encoder = _positive(training, "lr_encoder", "training", where)
    weight_decay = _positive(training, "weight_decay", "training", where)
    batch_size = training.get("batch_size")
    if batch_size != "auto" and (
            not isinstance(batch_size, int) or isinstance(batch_size, bool) or batch_size < 1):
        raise RecipeError(f"{where}: training.batch_size must be a positive integer or \"auto\"")
    accumulation = training.get("grad_accum_steps")
    if not isinstance(accumulation, int) or isinstance(accumulation, bool) or accumulation < 1:
        raise RecipeError(f"{where}: training.grad_accum_steps must be at least 1")
    target = training.get("auto_batch_target_effective")
    if not isinstance(target, int) or isinstance(target, bool) or target < 1:
        raise RecipeError(f"{where}: training.auto_batch_target_effective must be at least 1")
    checkpointing = training.get("gradient_checkpointing")
    if not isinstance(checkpointing, bool):
        raise RecipeError(f"{where}: training.gradient_checkpointing must be true or false")
    use_ema = training.get("use_ema")
    if not isinstance(use_ema, bool):
        raise RecipeError(f"{where}: training.use_ema must be true or false")
    multi_scale = _text(training, "multi_scale", "training", where)
    if multi_scale not in ("off", "per-batch", "per-sample"):
        raise RecipeError(
            f"{where}: training.multi_scale must be off, per-batch or per-sample, was {multi_scale!r}")
    amp_dtype = _text(training, "amp_dtype", "training", where)
    if amp_dtype not in AMP_DTYPES:
        raise RecipeError(
            f"{where}: training.amp_dtype must be one of {list(AMP_DTYPES)}, was {amp_dtype!r}")
    backend = _text(training, "augmentation_backend", "training", where)
    if backend != "albumentations":
        raise RecipeError(
            f"{where}: training.augmentation_backend must be albumentations, the backend the "
            f"corpus config's transforms are written for, was {backend!r}")
    output_dir = _text(training, "output_dir", "training", where)
    return Training(
        corpus_config=corpus_config, corpus_dir=corpus_dir, dataset_file=dataset_file,
        epochs=epochs, lr=lr, lr_encoder=lr_encoder, weight_decay=weight_decay,
        batch_size=batch_size, grad_accum_steps=accumulation,
        auto_batch_target_effective=target, gradient_checkpointing=checkpointing, use_ema=use_ema,
        multi_scale=multi_scale, amp_dtype=amp_dtype, augmentation_backend=backend,
        output_dir=output_dir)


def _metrics(raw: Mapping[str, Any], where: str) -> tuple[tuple[str, ...], tuple[str, ...]]:
    metrics = _object(raw, "metrics", where)
    run = metrics.get("run")
    if not isinstance(run, list) or not all(isinstance(name, str) for name in run):
        raise RecipeError(f"{where}: metrics.run must be a list of metric names")
    missing = [name for name in RUN_METRICS if name not in run]
    if missing:
        raise RecipeError(
            f"{where}: metrics.run is missing {missing}; a run records VRAM, training time and mAP")
    report = metrics.get("fixture_report")
    if not isinstance(report, list) or tuple(report) != FIXTURE_COLUMNS:
        raise RecipeError(
            f"{where}: metrics.fixture_report must be the report's own columns, "
            f"{list(FIXTURE_COLUMNS)}, was {report!r}")
    return tuple(run), tuple(report)


def _export(raw: Mapping[str, Any], where: str) -> Export:
    export = _object(raw, "export", where)
    fmt = _text(export, "format", "export", where)
    if fmt != "onnx":
        raise RecipeError(f"{where}: export.format must be onnx, was {fmt!r}")
    opset = export.get("opset")
    if not isinstance(opset, int) or isinstance(opset, bool) or opset < 13:
        raise RecipeError(f"{where}: export.opset must be at least 13, was {opset!r}")
    quantization = _text(export, "quantization", "export", where)
    if quantization != "int8":
        raise RecipeError(
            f"{where}: export.quantization must be int8, the graph the app ships, was {quantization!r}")
    max_bytes = export.get("max_bytes")
    if not isinstance(max_bytes, int) or isinstance(max_bytes, bool) or max_bytes < 1:
        raise RecipeError(f"{where}: export.max_bytes must be a positive number of bytes")
    if max_bytes > MAX_SHIPPED_BYTES:
        raise RecipeError(
            f"{where}: export.max_bytes is {max_bytes}; the int8 detector is at most about "
            f"{MAX_SHIPPED_BYTES} bytes")
    calibration = _object(export, "calibration", where)
    split = _text(calibration, "split", "export.calibration", where)
    if split != "measurement":
        raise RecipeError(
            f"{where}: export.calibration.split must be measurement — the held-out deployment-domain "
            f"photographs the corpus never trains on — was {split!r}")
    record = _text(calibration, "record", "export.calibration", where)
    annotation = _text(calibration, "annotation", "export.calibration", where)
    count = calibration.get("count")
    if not isinstance(count, int) or isinstance(count, bool) or count < 1:
        raise RecipeError(f"{where}: export.calibration.count must be at least 1")
    return Export(
        format=fmt, opset=opset, quantization=quantization, max_bytes=max_bytes,
        calibration=Calibration(split=split, record=record, annotation=annotation, count=count))


def _evaluation(raw: Mapping[str, Any], where: str) -> Evaluation:
    evaluation = _object(raw, "evaluation", where)
    thresholds = evaluation.get("thresholds")
    if not isinstance(thresholds, list) or not thresholds:
        raise RecipeError(f"{where}: evaluation.thresholds must be a non-empty list of scores")
    values = []
    for value in thresholds:
        if not isinstance(value, (int, float)) or isinstance(value, bool) or not 0 < value < 1:
            raise RecipeError(
                f"{where}: evaluation.thresholds must be scores between 0 and 1, was {value!r}")
        values.append(float(value))
    if values != sorted(set(values)):
        raise RecipeError(f"{where}: evaluation.thresholds must be strictly ascending, without repeats")
    return Evaluation(thresholds=tuple(values))


def _object(raw: Mapping[str, Any], key: str, where: str) -> Mapping[str, Any]:
    value = raw.get(key)
    if not isinstance(value, dict):
        raise RecipeError(f"{where}: {key} must be an object")
    return value


def _text(raw: Mapping[str, Any], key: str, section: str, where: str) -> str:
    value = raw.get(key)
    if not isinstance(value, str) or not value.strip():
        raise RecipeError(f"{where}: {section}.{key} must be a non-empty string")
    return value


def _positive(raw: Mapping[str, Any], key: str, section: str, where: str) -> float:
    value = raw.get(key)
    if not isinstance(value, (int, float)) or isinstance(value, bool) or value <= 0:
        raise RecipeError(f"{where}: {section}.{key} must be a positive number")
    return float(value)
