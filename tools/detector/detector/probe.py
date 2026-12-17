"""The memory probe the GPU runbook runs before the training run, and what it records.

RF-DETR's recommendation is 8 GB of VRAM and the owner's GPU is a 4 GB GTX 1650 Ti Mobile, so the
runbook does not guess: it probes. The ladder is fixed by the recipe — RF-DETR Small at 512x512 first,
which is the target, then Nano at 384x384, the fallback — and within a size it tries an auto-batch
probe (`batch_size="auto"`, RF-DETR's own exponential search for the largest micro-batch that fits a
train step with AdamW state) and then batch 1. Both are run with gradient checkpointing on, because
that is what trading compute for memory means on 4 GB.

The first size that fits is the size the training run uses. If batch 1 does not fit at either size,
the recipe stops: the answer is a larger or cloud GPU for the training run, not a change of approach.

Each attempt records two kinds of number, because the auto-batch search's own peak is not the peak
the run will need: the search deliberately tries larger micro-batches until one fails, so its peak
includes a step that does not fit. So after the search settles on a batch, the probe measures that
batch's own train step — RF-DETR's probe again, capped at the settled batch — and records its peak
as the attempt's `peak_bytes`; the search's higher peak is kept beside it as `search_peak_bytes`.

Nothing here trains: each attempt builds the model, runs the probe's synthetic train steps and is
freed. [decide] and the record's shape are pure, so they are tested without a GPU; [run_probe] is the
one function that touches CUDA.
"""
from __future__ import annotations

import datetime as dt
import importlib.metadata
from collections.abc import Mapping
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from .config import Recipe
from .errors import RecipeError
from .records import read_json_object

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
    """What one probe attempt measured: whether a train step fitted, and at what peak VRAM."""

    attempt: Attempt
    fit: bool
    peak_bytes: int | None
    peak_reserved_bytes: int | None
    search_peak_bytes: int | None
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
                "peak_reserved_bytes": result.peak_reserved_bytes,
                "search_peak_bytes": result.search_peak_bytes,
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
    """Refuse a probe record that does not say what happened, or that contradicts itself.

    The decision must be the one [decide] makes from the attempts the record states: a record
    whose attempts say one thing and whose decision says another is not the probe's own answer, and
    the training run reads the decision.
    """
    where = "the probe record"
    if not isinstance(record.get("gpu"), str) or not record["gpu"].strip():
        raise RecipeError(f"{where}: the probe names the GPU it ran on")
    vram = record.get("vram_bytes")
    if not isinstance(vram, int) or isinstance(vram, bool) or vram <= 0:
        raise RecipeError(f"{where}: vram_bytes is the GPU's memory in bytes, was {vram!r}")
    attempts = record.get("attempts")
    if not isinstance(attempts, list) or not attempts:
        raise RecipeError(f"{where}: the probe records what each attempt did")
    results: list[AttemptResult] = []
    for entry in attempts:
        if not isinstance(entry, Mapping):
            raise RecipeError(f"{where}: each attempt is an object")
        size = entry.get("size")
        resolution = entry.get("resolution")
        batch = entry.get("batch_size")
        if size not in {known.name for known in recipe.sizes}:
            raise RecipeError(f"{where}: an attempt names an unknown size {size!r}")
        if not isinstance(resolution, int) or isinstance(resolution, bool):
            raise RecipeError(f"{where}: an attempt states its resolution in pixels")
        if batch != AUTO and (not isinstance(batch, int) or isinstance(batch, bool)):
            raise RecipeError(f"{where}: an attempt's batch is an integer or \"auto\"")
        if not isinstance(entry.get("fit"), bool):
            raise RecipeError(f"{where}: attempt {(size, resolution, batch)} must say whether it fitted")
        for field in ("peak_bytes", "peak_reserved_bytes", "search_peak_bytes"):
            value = entry.get(field)
            if value is not None and (
                    not isinstance(value, int) or isinstance(value, bool) or value < 0):
                raise RecipeError(f"{where}: attempt {(size, resolution, batch)}'s {field} is a "
                                  f"byte count or null")
        settled = entry.get("settled_batch")
        if settled is not None and (not isinstance(settled, int) or isinstance(settled, bool)):
            raise RecipeError(f"{where}: an attempt's settled_batch is an integer or null")
        results.append(AttemptResult(
            attempt=Attempt(size=size, resolution=resolution, batch_size=batch),
            fit=entry["fit"],
            peak_bytes=entry.get("peak_bytes"),
            peak_reserved_bytes=entry.get("peak_reserved_bytes"),
            search_peak_bytes=entry.get("search_peak_bytes"),
            settled_batch=settled,
            note=str(entry.get("note", "")),
        ))
    decision = record.get("decision")
    if not isinstance(decision, Mapping) or not isinstance(decision.get("refused"), bool):
        raise RecipeError(f"{where}: the probe states its decision")
    if decision["refused"]:
        if not isinstance(decision.get("reason"), str) or not decision["reason"].strip():
            raise RecipeError(f"{where}: a refused probe says why and what the fallback is")
    else:
        if not isinstance(decision.get("batch_size"), int) or decision["batch_size"] < 1:
            raise RecipeError(f"{where}: the decision states the batch the probe found fits")
        if not isinstance(decision.get("reason"), str) or not decision["reason"].strip():
            raise RecipeError(f"{where}: the decision says how it was reached")
    expected = decide(recipe, results)
    stated = (
        bool(decision["refused"]),
        decision.get("size"),
        decision.get("resolution"),
        decision.get("batch_size"),
    )
    from_attempts = (expected.refused, expected.size, expected.resolution, expected.batch_size)
    if stated != from_attempts:
        raise RecipeError(
            f"{where}: the decision {stated} is not what the recorded attempts make "
            f"{from_attempts}; the record contradicts itself")


def run_probe(recipe: Recipe) -> dict[str, Any]:
    """Run the ladder on the current CUDA GPU and return the record it made.

    Each attempt builds a fresh model of that size, measures one train step's peak memory with
    RF-DETR's own auto-batch probe, and is freed before the next attempt. No photograph is read and
    no epoch is trained: the probe answers one question, whether a train step fits 4 GB.
    """
    import gc

    import torch

    if not torch.cuda.is_available():
        raise RecipeError(
            "the probe needs a CUDA GPU and this machine has none; the runbook's probe measures the "
            "owner's 4 GB GPU before the training run")
    device = torch.device("cuda:0")
    gpu = torch.cuda.get_device_name(device)
    vram = int(torch.cuda.get_device_properties(device).total_memory)

    results: list[AttemptResult] = []
    for attempt in ladder(recipe):
        results.append(_probe_attempt(recipe, attempt, device, torch))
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


def _probe_attempt(recipe: Recipe, attempt: Attempt, device: Any, torch: Any) -> AttemptResult:
    """One attempt: build the size, run RF-DETR's own auto-batch probe, free it, report peak VRAM.

    The probe is the one `batch_size="auto"` runs in training: the same sizes, the same TrainConfig
    (its precision, its EMA headroom, its target count), on the same GPU. A `batch 1` attempt asks
    the same question with `max_micro_batch=1`, so a failure there is the smallest step there is
    not fitting. An auto-batch attempt whose search finds a batch settles on it and then measures
    that batch's own train step, so the recorded peak is the step the run will take rather than the
    larger candidate the search tried and rejected.
    """
    from rfdetr.training.auto_batch import resolve_auto_batch_config

    from .recipe import model_class, train_kwargs

    model = None
    train_config = None
    torch.cuda.empty_cache()
    torch.cuda.reset_peak_memory_stats()
    model = model_class(recipe, attempt.size)(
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

    def resolve(limit: int):
        return resolve_auto_batch_config(
            model.model,
            model.model_config,
            train_config,
            safety_margin=recipe.probe.safety_margin,
            max_micro_batch=limit,
            devices=1,
            probe_device=device,
        )

    limit = recipe.probe.max_micro_batch if attempt.batch_size == AUTO else 1
    try:
        result = resolve(limit)
        settled = int(result.safe_micro_batch)
        accum = int(getattr(result, "recommended_grad_accum_steps", 1))
        search_peak = int(torch.cuda.max_memory_allocated())
        if attempt.batch_size == AUTO:
            # Measure the settled batch's own train step: the search above deliberately tried
            # larger candidates until one failed, and their memory is not what the run will need.
            torch.cuda.reset_peak_memory_stats()
            resolve(settled)
            peak = int(torch.cuda.max_memory_allocated())
            reserved = int(torch.cuda.max_memory_reserved())
            note = (
                f"a train step fitted; auto-batch settled on {settled} (grad accumulation {accum}); "
                f"peak is that batch's own step, the search reached {search_peak} bytes"
            )
            return AttemptResult(attempt, True, peak, reserved, search_peak, settled, note)
        peak = int(torch.cuda.max_memory_allocated())
        reserved = int(torch.cuda.max_memory_reserved())
        return AttemptResult(attempt, True, peak, reserved, None, 1, "batch 1 fitted")
    except (RuntimeError, MemoryError) as error:
        # An out-of-memory step is the probe's answer; any other failure is a real one and re-raised.
        if not _is_out_of_memory(error):
            raise
        allocated = int(torch.cuda.max_memory_allocated())
        reserved = int(torch.cuda.max_memory_reserved())
        return AttemptResult(attempt, False, allocated or None, reserved or None, None, None,
                             f"out of memory: {error}")
    finally:
        if model is not None:
            del model
        if train_config is not None:
            del train_config
        torch.cuda.empty_cache()


def _is_out_of_memory(error: BaseException) -> bool:
    """Whether [error] is a step that did not fit, rather than a bug in the probe."""
    message = str(error).lower()
    return any(word in message for word in
               ("out of memory", "outofmemory", "micro_batch_size", "memory"))


def write_probe_record(recipe: Recipe, path: Path) -> dict[str, Any]:
    """Run the probe and write its record to [path]."""
    import json

    record = run_probe(recipe)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(record, indent=2) + "\n")
    return record


def load_probe_record(recipe: Recipe, path: Path) -> dict[str, Any]:
    """Read and validate the committed probe record."""
    record = read_json_object(path, "probe record")
    validate_probe_record(recipe, record)
    return record
