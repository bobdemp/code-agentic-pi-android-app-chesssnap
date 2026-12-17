#!/usr/bin/env python3
"""The detector's training recipe: fine-tune RF-DETR on the twelve-class corpus.

This is the command the GPU runbook's training step runs (issue #67); it is committed here so the
recipe, the config and the augmentation are the ones the spec asks for, and nothing in issue #66
runs it. It trains RF-DETR — Apache-2.0, from `rfdetr==1.13.2` — with no Ultralytics or YOLO code
or weights anywhere.

What it writes: the run's output directory (`build/detector-corpus/runs/<size>` by default) with
the checkpoints, and `run.json` beside them with the metrics a run records: peak VRAM, training
time, validation mAP, and the export and fixture report it points at. The fixture report itself is
written by `evaluate_detector.py` from the exported ONNX file, and patched into `run.json` with
`--record`.

    tools/detector/.venv/bin/python tools/detector/train_detector.py
"""
from __future__ import annotations

import argparse
import datetime
import json
import sys
import time
from pathlib import Path

TOOL = Path(__file__).resolve().parent
REPO = TOOL.parents[1]
if str(TOOL) not in sys.path:
    sys.path.insert(0, str(TOOL))

from detector.config import CLASSES, load_recipe  # noqa: E402
from detector.errors import RecipeError  # noqa: E402
from detector.recipe import corpus_augmentation, corpus_classes, model_kwargs, train_kwargs  # noqa: E402


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--recipe", type=Path, default=TOOL / "config.json")
    parser.add_argument("--probe-record", type=Path, default=TOOL / "probe-record.json")
    parser.add_argument("--repo", type=Path, default=REPO)
    parser.add_argument("--size", choices=("small", "nano"), default=None,
                        help="defaults to the size the probe decided")
    parser.add_argument("--epochs", type=int, default=None)
    parser.add_argument("--batch-size", type=int, default=None,
                        help="defaults to the batch the probe decided")
    args = parser.parse_args()

    recipe = load_recipe(args.recipe)
    repo = args.repo

    probe = _read_json(args.probe_record)
    decision = probe.get("decision", {})
    if args.size is None:
        if decision.get("refused") or not decision.get("size"):
            raise RecipeError(
                "the probe refused both sizes on this GPU; the answer is a larger or cloud GPU for "
                "the training run, not a change of approach")
        size_name = decision["size"]
    else:
        size_name = args.size
    batch_size = args.batch_size if args.batch_size is not None else decision.get("batch_size")
    if not isinstance(batch_size, int) or batch_size < 1:
        raise RecipeError("the run needs the batch the probe found fits, or --batch-size")

    corpus_config = repo / recipe.training.corpus_config
    corpus_dir = repo / recipe.training.corpus_dir
    _require_corpus(corpus_dir, corpus_config, recipe)

    import torch
    import rfdetr

    if not torch.cuda.is_available():
        raise RecipeError("the training run needs a CUDA GPU; issue #67 runs it on the owner's GPU")

    model_class = {"small": rfdetr.RFDETRSmall, "nano": rfdetr.RFDETRNano}[size_name]
    # The default `pretrain_weights` is RF-DETR's own published Apache-2.0 COCO checkpoint, which
    # the twelve-class head is fine-tuned from; the head's classes are re-initialised to the twelve.
    model = model_class(**model_kwargs(recipe, size_name))
    kwargs = train_kwargs(
        recipe,
        size_name,
        dataset_dir=corpus_dir,
        augmentation=corpus_augmentation(corpus_config),
        batch_size=batch_size,
    )
    if args.epochs is not None:
        kwargs["epochs"] = args.epochs
    output_dir = Path(recipe.training.output_dir) / size_name
    kwargs["output_dir"] = str(output_dir)
    output_dir.mkdir(parents=True, exist_ok=True)

    print(f"training {size_name} at {recipe.size(size_name).resolution}x"
          f"{recipe.size(size_name).resolution}, batch {batch_size}, {kwargs['epochs']} epochs")
    torch.cuda.reset_peak_memory_stats()
    started = time.perf_counter()
    model.train(**kwargs)
    train_seconds = time.perf_counter() - started
    vram_bytes = int(torch.cuda.max_memory_allocated())
    finished_at = datetime.datetime.now(datetime.UTC).strftime("%Y-%m-%dT%H:%M:%SZ")

    # The run's validation mAP, on the corpus's validation split the split hash kept out of training.
    metrics = model.evaluate(split="val", dataset_dir=str(corpus_dir), batch_size=batch_size,
                             num_workers=2)
    validation = {
        "mAP_50_95": float(metrics.get("val/mAP_50_95", metrics.get("test/mAP_50_95", 0.0))),
        "mAP_50": float(metrics.get("val/mAP_50", metrics.get("test/mAP_50", 0.0))),
    }
    # A run record needs the export and the fixture report, which come after this step; the numbers
    # are kept here and the complete record is written once both exist (`evaluate_detector.py`).
    partial = {
        "classes": list(recipe.classes),
        "model": {"name": size_name, "resolution": recipe.size(size_name).resolution},
        "on_device": torch.cuda.get_device_name(0),
        "epochs": kwargs["epochs"],
        "batch_size": batch_size,
        "grad_accum_steps": kwargs["grad_accum_steps"],
        "gradient_checkpointing": recipe.training.gradient_checkpointing,
        "vram_bytes": vram_bytes,
        "train_seconds": round(train_seconds, 1),
        "finished_at": finished_at,
        "validation": validation,
        "checkpoint": str(output_dir / "checkpoint_best_total.pth"),
    }
    (output_dir / "run.json").write_text(json.dumps(partial, indent=2) + "\n")
    print(json.dumps(partial, indent=2))
    print()
    print("Next: export the detector (export_detector.py), then evaluate it (evaluate_detector.py).")
    return 0


def _require_corpus(corpus_dir: Path, corpus_config: Path, recipe) -> None:
    """The staged corpus is there, holds the twelve classes, and has a training and validation split."""
    for split in ("train", "valid"):
        annotations = corpus_dir / split / "_annotations.coco.json"
        if not annotations.is_file():
            raise RecipeError(
                f"{annotations}: no staged corpus; run tools/detector-corpus/build_corpus.py first")
        raw = json.loads(annotations.read_text())
        names = tuple(entry["name"] for entry in raw.get("categories", []))
        if names != CLASSES:
            raise RecipeError(
                f"{annotations}: categories are {list(names)}, not the twelve in the app's slot order")
    if corpus_classes(corpus_config) != recipe.classes:
        raise RecipeError(
            f"{corpus_config}: the corpus config's classes are not the recipe's twelve")


def _read_json(path: Path) -> dict:
    try:
        return json.loads(Path(path).read_text())
    except OSError as error:
        raise RecipeError(f"{path}: cannot read {error}") from error
    except json.JSONDecodeError as error:
        raise RecipeError(f"{path}: not JSON: {error}") from error


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except RecipeError as error:
        print(f"refused: {error}", file=sys.stderr)
        raise SystemExit(1)
