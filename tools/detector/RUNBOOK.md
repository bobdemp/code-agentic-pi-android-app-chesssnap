# The GPU runbook: training the detector on a 4 GB GPU

This is the runbook for the training run that produces the app's detector. It stops at the run:
**nothing here trains the detector** — the run is
[issue #67](https://github.com/bobdemp/code-agentic-pi-android-app-chesssnap/issues/67). What is
here is the recipe, the memory probe, the record of what the probe measured on the owner's GPU, and
what a run must write down.

## The GPU, and why it needs a probe

The owner's GPU is an **NVIDIA GeForce GTX 1650 Ti** with **4 GB of VRAM** (4096 MiB nominal;
PyTorch reports 3,912,892,416 bytes usable). RF-DETR's published recommendation is 8 GB, so the
target model — RF-DETR Small at 512×512 — is not expected to fit on paper. It is measured, not
assumed: the probe runs first, and its answer decides the size and the batch the run trains at.

The recipe's own settings for a 4 GB GPU (`config.json`):

- **Gradient checkpointing on.** Activations are recomputed in the backward pass instead of kept,
  trading compute for memory. `model.gradient_checkpointing = true`.
- **Multi-scale augmentation off.** RF-DETR's default multi-scale training draws crops up to 1.5×
  the resolution (544 px for Nano, 672 px for Small), and its batch probe sizes for the largest of
  them. Multi-scale is off so the probe measures the size the run actually trains at; scale and
  perspective augmentation are still applied by the corpus's own transform config.
- **A fixed effective batch target of 16**, with RF-DETR's EMA headroom (0.7) applied to the
  probed micro-batch and the remainder of the effective batch reached by gradient accumulation.
- **EMA on**, **AdamW** with the recipe's learning rates.

## The memory measures

A probe attempt records the two numbers PyTorch reports for the CUDA allocator, and the decision
uses them:

| Measure | What it is |
|---|---|
| `torch.cuda.max_memory_allocated()` | **peak allocated bytes** of the measured train step: the model, its gradients, optimizer state (AdamW's two buffers per trainable parameter, allocated on the shadow optimizer's first step), and the activations the step retains |
| `torch.cuda.max_memory_reserved()` | **peak reserved bytes**: what the caching allocator took from the driver. It is at least the allocated peak, and it is the number that has to stay under the device's usable VRAM |
| `torch.cuda.get_device_properties(0).total_memory` | the GPU's usable VRAM, the budget an attempt is measured against |
| `search_peak_bytes` | for an auto-batch attempt, the peak the **search** reached: the exponential search tries larger micro-batches until one fails, so this includes a step that did not fit. It is recorded beside the settled batch's own peak, not in place of it |

The probe is RF-DETR's own (`rfdetr.training.auto_batch.resolve_auto_batch_config`), the same one
`batch_size="auto"` runs in training, so it measures the precision the run uses (fp16 autocast on
this pre-Ampere GPU), the shadow AdamW state, and the worst-case 32 targets an image can hold on a
chess board.

## The probe, and what happens if 4 GB cannot hold either size

```sh
python3 -m venv tools/detector/.venv
. tools/detector/.venv/bin/activate
uv pip install --index-url https://download.pytorch.org/whl/cu126 torch torchvision
uv pip install "rfdetr[train,onnx,augment]==1.13.2" pillow numpy onnxruntime onnx

python tools/detector/run_probe.py          # writes tools/detector/probe-record.json
```

The probe walks this ladder, in order, on the GPU:

| Attempt | Size | Resolution | Batch | Gradient checkpointing |
|---|---|---|---|---|
| 1 | RF-DETR Small | 512×512 | `"auto"` — RF-DETR's exponential search for the largest micro-batch that fits a train step | on |
| 2 | RF-DETR Small | 512×512 | 1 | on |
| 3 | RF-DETR Nano | 384×384 | `"auto"` | on |
| 4 | RF-DETR Nano | 384×384 | 1 | on |

- **The first size that fits is the size the run trains.** Small is the target; its auto-batch probe
  is tried first, then batch 1 (the smallest train step there is). Only if both fail is Nano tried,
  auto-batch first, then batch 1.
- **If neither size fits at batch 1**, the answer is a **larger or cloud GPU for the training run,
  not a change of approach.** The runbook stops there; the probe record says `"refused": true` with
  that reason, and no training run follows. The detector approach, the RF-DETR family and the
  Recogniser seam stay as they are.

## What actually happened

Measured on 2026-12-17 on the owner's GPU with `run_probe.py`, PyTorch 2.14.1+cu126, RF-DETR
1.13.2, gradient checkpointing on. The record is committed in
[`probe-record.json`](probe-record.json).

| Attempt | Fitted? | Peak allocated (settled step) | Peak reserved | Search reached | Settled batch | Grad accumulation |
|---|---|---|---|---|---|---|
| Small 512, auto-batch | **yes** | 1,874 MiB (1,964,795,904 B) | 2,288 MiB | 3,381 MiB | **4** | 4 |
| Small 512, batch 1 | yes | 900 MiB (943,580,160 B) | 958 MiB | — | 1 | 16 |
| Nano 384, auto-batch | yes | 1,841 MiB (1,930,930,688 B) | 2,512 MiB | 3,354 MiB | 6 | 3 |
| Nano 384, batch 1 | yes | 760 MiB (797,396,480 B) | 808 MiB | — | 1 | 16 |

**The decision: RF-DETR Small at 512×512, micro-batch 4, gradient accumulation 4 (effective batch
16).** Small fits the 4 GB GPU, so the Nano fallback is not taken. Its settled batch's train step
peaks at 1,874 MiB of the 3,732 MiB PyTorch reports usable, and reserves 2,288 MiB — well inside the
recipe's 0.9 safety margin (3,358 MiB) and leaving room for the run's validation pass and the
loader's pinned memory. The auto-batch search's own peak (3,381 MiB) is the larger candidate it
tried and rejected on the way to batch 4; it is recorded beside the settled step, not as its cost.

Two warnings the probe logged are recorded rather than hidden:

- RF-DETR warns that one of 465 trainable parameters received no gradient from the synthetic probe
  batch, so its optimizer state is not modelled. It is a single parameter; the probe keeps the EMA
  headroom of 0.7 on top, which is the margin that covers it.
- With `pretrain_weights=None` the backbone is randomly initialised for the probe (no download, and
  the memory footprint is the architecture's). The training run loads RF-DETR's published Apache-2.0
  COCO checkpoint and re-initialises the twelve-class head.

## The training run (#67 — not run here)

```sh
python tools/detector/train_detector.py \
    --probe-record tools/detector/probe-record.json
```

It trains RF-DETR Small at 512×512, batch 4 (the probe's answer), on the corpus
`tools/detector-corpus/build_corpus.py` staged (`build/detector-corpus/corpus`: 2,178 train images,
318 validation images, and the twenty-photograph measurement split), with the corpus config's seven
augmentations and the recipe's hyperparameters. The run's checkpoint is kept outside the repository
(`build/detector-corpus/runs/`); the ONNX file, the pins and the run record are what is kept.

**The metrics the run records** (specified in `config.json` under `metrics`; refused by
`detector.recipe.validate_run_record` if any is missing):

| Metric | Where it comes from |
|---|---|
| VRAM | `torch.cuda.max_memory_allocated()` across the run — the peak the run needed |
| Training time | wall-clock seconds for the fine-tune |
| mAP | COCO `val/mAP_50_95` and `val/mAP_50` on the corpus's validation split (`model.evaluate(split="val")`) |
| The fixture report's own columns | the exported ONNX file replayed through `evaluate_detector.py`: `squares_right`, `pieces_right`, `empty_right`, `unclear`, `wrong_squares`, `exactly_right`, `millis` per board, with the `pieces_total` and `empty_total` the Pieces and Empty cells are stated over |

## The export (#67 runs it)

```sh
python tools/detector/export_detector.py \
    --size small \
    --checkpoint build/detector-corpus/runs/small/checkpoint_best_total.pth
```

- RF-DETR's ONNX export writes the **FP32 graph** (`detector-small.onnx`) and the **static int8
  graph** (`detector-small_int8.onnx`) derived from it, quantising matrix multiplies only.
- The int8 activation ranges are **calibrated on the twenty held-out deployment-domain
  photographs** — the owner's own boards, the corpus's measurement split, never trained on and never
  tuned on. `export_detector.py` refuses a calibration set that is not those twenty, or that appears
  in the training splits.
- The **score floor** is tuned on the corpus's validation split over the recipe's threshold grid (the
  threshold with the best detection F1 at IoU 0.5) and recorded in `export.json` with the graph.
  It is not chosen by hand.
- `export.json` records the FP32 graph's SHA-256 and size, the int8 graph's SHA-256 and size (at
  most 40 MB), the calibration photographs by board id and SHA-256, the input shape and the two
  output names (`dets`, `labels`).
- Measured while this tooling was written, on an RF-DETR Small at 512 with a twelve-class head
  (random weights, so the same graph shape the run will export): the FP32 graph is **118 MB**
  (123,633,998 B) and the int8 graph **37.6 MB** (39,395,455 B) — inside the 40 MB budget, and the
  same input `[1, 3, 512, 512]` with outputs `dets` `[1, 300, 4]` and `labels` `[1, 300, 13]` the
  app's decoder reads. The exported graph runs at about 340 ms a photograph on this machine's CPU.

## The evaluation

```sh
python tools/detector/evaluate_detector.py \
    --onnx build/detector-corpus/export/small/detector-small_int8.onnx \
    --export-record build/detector-corpus/export/small/export.json
```

It replays the exported int8 graph over every fixture board — the spike's six photographs, the
owner's board and the twenty held out — in `AccuracyReport.kt`'s own columns, so its rows are
comparable with the rows the two classifiers it replaces are measured by. The spike's boards are
placed through the outline the spike recorded (`predictions.json`'s `detected_quad`), the owner's
board through the Adjust outline the owner set (`manifest.json`), and the twenty held out through
`quad` — the grid their annotation was drawn from, not the axis-aligned `recogniser` rectangle that
sits up to half a cell off the squares on a rotated board (issue #72). No Digital-board row is
produced by this tooling yet: the drawn boards are measured in the app's own report, and the owner's
screenshots are still awaited.

| Board | Kind | Squares | Pieces | Empty | Unclear | Wrong squares | Exactly right | Read |
|---|---|---|---|---|---|---|---|---|

The owner's bar is reported beside the boards and on the owner's set, never a gate:

**The owner's bar:** at least 94% of squares right and no more than two wrong squares on any one board.

The report names the graph it replayed, its SHA-256 and the score floor. `--run-record` also
completes the run record with the report's rows.

## What each run keeps, and what it does not

- **Kept:** the recipe and config, the probe record, the run record (VRAM, training time, mAP, the
  fixture report's rows), the FP32 and int8 ONNX graphs with their pins, the export record, and the
  Licence notice's detector and dataset entries when the weight ships (#68).
- **Not committed:** the training checkpoint, the corpus photographs, the run's output directory.
