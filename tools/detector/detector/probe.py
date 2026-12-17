"""The memory probe the GPU runbook runs before the training run, and what it records.

RF-DETR's recommendation is 8 GB of VRAM and the owner's GPU is a 4 GB GTX 1650 Ti Mobile, so the
runbook does not guess: it probes. The ladder is fixed by the recipe — RF-DETR Small at 512x512 first,
which is the target, then Nano at 384x384, the fallback — and within a size it tries an auto-batch
probe (`batch_size="auto"`, RF-DETR's own exponential search for the largest micro-batch that fits a
train step with AdamW state) and then batch 1. Both are run with gradient checkpointing on, because
that is what trading compute for memory means on 4 GB.

The first size that fits is the size the training run uses. If batch 1 does not fit at either size,
the recipe stops: the answer is a larger or cloud GPU for the training run, not a change of approach.

Nothing here trains: each attempt builds the model, runs the probe's synthetic train steps and is
freed. [decide] and the record's shape are pure, so they are tested without a GPU; [run_probe] is the
one function that touches CUDA.
"""
from __future__ import annotations

import json
from dataclasses import dataclass
from pathlib import Path
from collections.abc import Mapping
from typing import Any

from .config import Recipe
from .errors import RecipeError

#: What a probe attempt asks for, before any GPU is touched.
AUTO = "auto"


@dataclass(frozen=True)
class Attempt:
    """One probe attempt: a size and the batch it tries to fit a train step at."""

    size: str
    resolution: int
    batch_size: int | str

    def label(self) -> str:
        batch = "auto-batch" if self.batch_size == AUTO else f"batch {self.batch_size}"
        return f"{self.size} at {self.resolution}x{self.resolution}, {batch}"


@dataclass(frozen=True)
class AttemptResult:
    """What one probe attempt did: whether a train step fitted, and at what peak VRAM."""

    attempt: Attempt
    fit: bool
    peak_bytes: int | None
    settled_batch: int | None
    note: str


@dataclass(frozen=True)
class Decision:
    """Which size the run trains, or the refusal that says the GPU is the thing to change."""

    refused: bool
    size: str | None
    resolution: int | None
    batch_size: int | None
    reason: str


def ladder(recipe: Recipe) -> tuple[Attempt, ...]:
    """The attempts the probe runs, in order: each size's auto-batch probe, then its batch 1."""
    attempts = []
    for size in recipe.sizes:
        attempts.append(Attempt(size=size.name, resolution=size.resolution, batch_size=AUTO))
        attempts.append(Attempt(size=size.name, resolution=size.resolution, batch_size=1))
    return tuple(attempts)


def decide(recipe: Recipe, results: list[AttemptResult]) -> Decision:
    """The first size that fits, from what the attempts did; or the recipe's stated fallback.

    Attempts are read in the ladder's order whatever order they were given in, so a Nano reading that
    happened to fit cannot be chosen while Small has an attempt that fits.
    """
    by_attempt = {result.attempt: result for result in results}
    for attempt in ladder(recipe):
        result = by_attempt.get(attempt)
        if result is None or not result.fit:
            continue
        batch = result.settled_batch if result.settled_batch is not None else 1
        if batch < 1:
            continue
        how = (
            f"auto-batch settled on {batch}"
            if attempt.batch_size == AUTO
            else "batch 1 fitted"
        )
        return Decision(
            refused=False, size=attempt.size, resolution=attempt.resolution, batch_size=batch,
            reason=f"{attempt.label()}: {how}",
        )
    return Decision(
        refused=True, size=None, resolution=None, batch_size=None,
        reason=(
            "batch 1 did not fit at either size; the answer is "
            f"{recipe.probe.fallback}"
        ),
    )


def probe_record(
    recipe: Recipe,
    gpu: str,
    vram_bytes: int,
    torch_version: str,
    rfdetr_version: str,
    ran_at: str,
    results: list[AttemptResult],
) -> dict[str, Any]:
    """The probe's record: what the GPU is, what each attempt measured, and what it decided."""
    decision = decide(recipe, results)
    record = {
        "issue": 66,
        "ran_at": ran_at,
        "gpu": gpu,
        "vram_bytes": vram_bytes,
        "torch": torch_version,
        "rfdetr": rfdetr_version,
        "gradient_checkpointing": recipe.probe.gradient_checkpointing,
        "attempts": [
            {
                "size": result.attempt.size,
                "resolution": result.attempt.resolution,
                "batch_size": result.attempt.batch_size,
                "fit": result.fit,
                "peak_bytes": result.peak_bytes,
                "settled_batch": result.settled_batch,
                "note": result.note,
            }
            for result in results
        ],
        "decision": {
            "refused": decision.refused,
            "size": decision.size,
            "resolution": decision.resolution,
            "batch_size": decision.batch_size,
            "reason": decision.reason,
        },
    }
    validate_probe_record(recipe, record)
    return record


def validate_probe_record(recipe: Recipe, record: Mapping[str, Any]) -> None:
    """Refuse a probe record that does not say what happened, or contradicts the recipe."""
    where = "the probe record"
    if not isinstance(record.get("gpu"), str) or not record["gpu"].strip():
        raise RecipeError(f"{where}: the probe names the GPU it ran on")
    vram = record.get("vram_bytes")
    if not isinstance(vram, int) or isinstance(vram, bool) or vram <= 0:
        raise RecipeError(f"{where}: vram_bytes is the GPU's memory in bytes, was {vram!r}")
    attempts = record.get("attempts")
    if not isinstance(attempts, list) or not attempts:
        raise RecipeError(f"{where}: the probe records what each attempt did")
    seen = set()
    for entry in attempts:
        if not isinstance(entry, Mapping):
            raise RecipeError(f"{where}: each attempt is an object")
        key = (entry.get("size"), entry.get("resolution"), entry.get("batch_size"))
        seen.add(key)
        if not isinstance(entry.get("fit"), bool):
            raise RecipeError(f"{where}: attempt {key} must say whether it fitted")
        peak = entry.get("peak_bytes")
        if peak is not None and (not isinstance(peak, int) or isinstance(peak, bool) or peak < 0):
            raise RecipeError(f"{where}: attempt {key}'s peak_bytes is a byte count or null")
    decision = record.get("decision")
    if not isinstance(decision, Mapping) or not isinstance(decision.get("refused"), bool):
        raise RecipeError(f"{where}: the probe states its decision")
    if decision["refused"]:
        if not isinstance(decision.get("reason"), str) or not decision["reason"].strip():
            raise RecipeError(f"{where}: a refused probe says why and what the fallback is")
    else:
        size = decision.get("size")
        if size not in {entry.name for entry in recipe.sizes}:
            raise RecipeError(f"{where}: the decision names one of the recipe's sizes, was {size!r}")
        if not isinstance(decision.get("batch_size"), int) or decision["batch_size"] < 1:
            raise RecipeError(f"{where}: the decision states the batch the probe found fits")


def run_probe(recipe: Recipe) -> dict[str, Any]:
    """Run the ladder on the current CUDA GPU and return the record it made.

    Each attempt builds a fresh model of that size, measures one train step's peak memory with
    RF-DETR's own auto-batch probe, and is freed before the next attempt. No photograph is read and
    no epoch is trained: the probe answers one question, whether a train step fits 4 GB.
    """
    import datetime as dt
    import gc
    import importlib.metadata
    import torch
    import rfdetr

    if not torch.cuda.is_available():
        raise RecipeError(
            "the probe needs a CUDA GPU and this machine has none; the runbook's probe measures the "
            "owner's 4 GB GPU before the training run")
    device = torch.device("cuda:0")
    gpu = torch.cuda.get_device_name(device)
    vram = int(torch.cuda.get_device_properties(device).total_memory)

    results: list[AttemptResult] = []
    for attempt in ladder(recipe):
        results.append(_probe_attempt(recipe, attempt, device, torch, rfdetr))
        gc.collect()
        torch.cuda.empty_cache()
    return probe_record(
        recipe,
        gpu=gpu,
        vram_bytes=vram,
        torch_version=str(torch.__version__),
        rfdetr_version=importlib.metadata.version("rfdetr"),
        ran_at=dt.datetime.now(dt.UTC).strftime("%Y-%m-%dT%H:%M:%SZ"),
        results=results,
    )


def _probe_attempt(recipe: Recipe, attempt: Attempt, device: Any, torch: Any,
                   rfdetr: Any) -> AttemptResult:
    """One attempt: build the size, run RF-DETR's own auto-batch probe, free it, report peak VRAM.

    The probe is the one `batch_size="auto"` runs in training: the same sizes, the same TrainConfig
    (its precision, its EMA headroom, its target count), on the same GPU. A `batch 1` attempt asks
    the same question with `max_micro_batch=1`, so a failure there is the smallest step there is
    not fitting.
    """
    from rfdetr.training.auto_batch import resolve_auto_batch_config

    from .recipe import train_kwargs

    torch.cuda.empty_cache()
    torch.cuda.reset_peak_memory_stats()
    classes = {"small": rfdetr.RFDETRSmall, "nano": rfdetr.RFDETRNano}
    model_class = classes.get(attempt.size)
    if model_class is None:
        raise RecipeError(f"the probe has no RF-DETR class for size {attempt.size!r}")
    model = model_class(
        num_classes=len(recipe.classes),
        resolution=attempt.resolution,
        gradient_checkpointing=recipe.probe.gradient_checkpointing,
        pretrain_weights=None,
    )
    # The model has to sit on the probed GPU before the probe runs, as RFDETR.train() leaves it.
    model.model.model.to(device)
    kwargs = train_kwargs(recipe, attempt.size, dataset_dir=Path("probe"),
                          batch_size=attempt.batch_size)
    kwargs["num_workers"] = 0
    train_config = model.get_train_config(**kwargs)
    limit = recipe.probe.max_micro_batch if attempt.batch_size == AUTO else 1
    try:
        result = resolve_auto_batch_config(
            model.model,
            model.model_config,
            train_config,
            safety_margin=recipe.probe.safety_margin,
            max_micro_batch=limit,
            devices=1,
            probe_device=device,
        )
        peak = int(torch.cuda.max_memory_allocated())
        settled = int(result.safe_micro_batch)
        accum = int(getattr(result, "recommended_grad_accum_steps", 1))
        if attempt.batch_size == AUTO:
            note = f"a train step fitted; auto-batch settled on {settled} (grad accumulation {accum})"
            return AttemptResult(attempt, True, peak, settled, note)
        return AttemptResult(attempt, True, peak, 1, "batch 1 fitted")
    except (RuntimeError, MemoryError) as error:
        # An out-of-memory step is the probe's answer; any other failure is a real one and re-raised.
        if not _is_out_of_memory(error):
            raise
        peak = int(torch.cuda.max_memory_reserved())
        return AttemptResult(attempt, False, peak or None, None, f"out of memory: {error}")
    finally:
        del model, train_config
        torch.cuda.empty_cache()


def _is_out_of_memory(error: BaseException) -> bool:
    """Whether [error] is a step that did not fit, rather than a bug in the probe."""
    message = str(error).lower()
    return any(word in message for word in
               ("out of memory", "outofmemory", "micro_batch_size", "memory"))


def write_probe_record(recipe: Recipe, path: Path) -> dict[str, Any]:
    """Run the probe and write its record to [path]."""
    record = run_probe(recipe)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(record, indent=2) + "\n")
    return record


def load_probe_record(recipe: Recipe, path: Path) -> dict[str, Any]:
    """Read and validate the committed probe record."""
    path = Path(path)
    try:
        raw = json.loads(path.read_text())
    except OSError as error:
        raise RecipeError(f"{path}: cannot read the probe record: {error}") from error
    except json.JSONDecodeError as error:
        raise RecipeError(f"{path}: the probe record is not JSON: {error}") from error
    if not isinstance(raw, dict):
        raise RecipeError(f"{path}: the probe record must be a JSON object")
    validate_probe_record(recipe, raw)
    return raw
