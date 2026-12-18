# The GPU runbook: training the detector on a 4 GB GPU

This is the runbook for the training run that produces the app's detector. The run is
[issue #67](https://github.com/bobdemp/code-agentic-pi-android-app-chesssnap/issues/67), and it has
run on the owner's GPU: what it measured is recorded here and in [`run.json`](run.json),
[`export.json`](export.json) and [`fixtures.md`](fixtures.md). What is here is the recipe the run
follows, the memory probe that sizes it, the record of what the probe measured, and the numbers the
run produced.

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
- **fp32, no autocast** (`amp_dtype: "fp32"`). The owner's GTX 1650 Ti is a pre-Ampere card with no
  tensor cores, and autocast fp16 measured **3.6× slower** there than fp32 for the same train step: a
  batch-4 step at 512 took 3.75 s in fp16 autocast against 1.03 s in fp32. fp32 costs memory (a
  smaller micro-batch, so the probe settled on 2 rather than 4) and returns more than it costs in
  wall clock: the fp32 run finished an epoch in **12.9 minutes** (6 h 27 min for 30), where fp16 at
  its measured 3.75 s a step would have taken about 34 minutes an epoch.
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
`batch_size="auto"` runs in training, so it measures the precision the run uses (fp32 — see above),
the shadow AdamW state, and the worst-case 32 targets an image can hold on a chess board.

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

Measured on 2026-12-18 on the owner's GPU with `run_probe.py` in the precision the recipe now trains
in (fp32), PyTorch 2.14.1+cu126, RF-DETR 1.13.2, gradient checkpointing on. The record is committed
in [`probe-record.json`](probe-record.json).

| Attempt | Fitted? | Peak allocated (settled step) | Peak reserved | Search reached | Settled batch | Grad accumulation |
|---|---|---|---|---|---|---|
| Small 512, auto-batch | **yes** | 1,448 MiB (1,518,369,792 B) | 1,766 MiB | 3,333 MiB | **2** | 8 |
| Small 512, batch 1 | yes | 992 MiB (1,040,671,744 B) | 1,130 MiB | — | 1 | 16 |
| Nano 384, auto-batch | yes | 1,825 MiB (1,913,320,960 B) | 2,148 MiB | 3,432 MiB | 4 | 4 |
| Nano 384, batch 1 | yes | 827 MiB (867,492,352 B) | 960 MiB | — | 1 | 16 |

**The decision: RF-DETR Small at 512×512, micro-batch 2, gradient accumulation 8 (effective batch
16).** Small fits the 4 GB GPU, so the Nano fallback is not taken. Its settled batch's train step
peaks at 1,448 MiB of the 3,732 MiB PyTorch reports usable, and reserves 1,766 MiB — inside the
recipe's 0.9 safety margin (3,358 MiB) and leaving room for the run's validation pass and the
loader's pinned memory. The auto-batch search's own peak (3,333 MiB) is the larger candidate it
tried and rejected on the way to batch 2; it is recorded beside the settled step, not as its cost.

The same ladder measured in fp16 autocast on 2026-12-17 settled on a larger micro-batch (Small 4,
Nano 6) because autocast keeps fewer activations in fp32. It was dropped for the reason the recipe
states: on this card fp16 autocast runs a train step 3.6× slower than fp32, and the larger batch
does not buy the time back. The probe was re-run in fp32 so the record quotes the precision the run
trains in rather than a precision it does not use.

Two warnings the probe logged are recorded rather than hidden:

- RF-DETR warns that one of 465 trainable parameters received no gradient from the synthetic probe
  batch, so its optimizer state is not modelled. It is a single parameter; the probe keeps the EMA
  headroom of 0.7 on top, which is the margin that covers it.
- With `pretrain_weights=None` the backbone is randomly initialised for the probe (no download, and
  the memory footprint is the architecture's). The training run loads RF-DETR's published Apache-2.0
  COCO checkpoint and re-initialises the twelve-class head.

## The training run (#67) and what it produced

```sh
python tools/detector/train_detector.py \
    --probe-record tools/detector/probe-record.json
```

It trains RF-DETR Small at 512×512, batch 2 (the probe's answer) with gradient accumulation 8 to the
recipe's effective batch of 16, on the corpus
`tools/detector-corpus/build_corpus.py` staged (`build/detector-corpus/corpus`: 2,178 train images,
318 validation images, and the twenty-photograph measurement split), with the corpus config's seven
augmentations and the recipe's hyperparameters. The run's checkpoint is kept outside the repository
(`build/detector-corpus/runs/`); the ONNX file, the pins and the run record are what is kept.

**What actually happened** ([`run.json`](run.json)): the owner's GTX 1650 Ti, 2026-12-18, PyTorch
2.14.1+cu126, RF-DETR 1.13.2, fp32, gradient checkpointing on.

| | Measured |
|---|---|
| Epochs | **30** — the recipe's |
| Micro-batch / accumulation | **2 / 8** — the probe's answer, effective batch 16 |
| Peak VRAM | **1,689 MiB** (1,771,312,128 B) of `torch.cuda.max_memory_allocated()` across the run |
| Training time | **23,222.4 s** — 6 h 27 min, about 13 minutes an epoch |
| Validation mAP | **0.8945** `mAP_50_95`, **0.9982** `mAP_50` on the corpus's validation split |

The EMA track improved on 25 of the 30 epochs — 0.755 on the first, 0.8944 on the last — and the
best was promoted into `checkpoint_best_total.pth`, the checkpoint the export took. The run stayed
inside its probe's budget: the probe's settled step **reserved** 1,766 MiB (allocated 1,448 MiB),
and the run's peak **allocated** was 1,689 MiB, 241 MiB up on the probe's step — the EMA copy,
the validation pass and the loader that the 0.9 safety margin (3,358 MiB on reserved) leaves room
for. The precision that made this 6.5 hours rather than the 17 fp16 autocast projected is the
recipe's fp32.

**The metrics the run records** (specified in `config.json` under `metrics`; refused by
`detector.recipe.validate_run_record` if any is missing):

| Metric | Where it comes from |
|---|---|
| VRAM | `torch.cuda.max_memory_allocated()` across the run — the peak the run needed |
| Training time | wall-clock seconds for the fine-tune |
| mAP | COCO `val/mAP_50_95` and `val/mAP_50` on the corpus's validation split (`model.evaluate(split="val")`) |
| The fixture report's own columns | the exported ONNX file replayed through `evaluate_detector.py`: `squares_right`, `pieces_right`, `empty_right`, `unclear`, `wrong_squares`, `exactly_right`, `millis` per board, with the `pieces_total` and `empty_total` the Pieces and Empty cells are stated over |

## The export

```sh
# what was run: the export goes to the gitignored build tree, and the int8 graph and its record are
# copied into tools/ — the graph into the app's own weights directory, where the pin in
# tools/recogniser-spike/model-pins.tsv and the build's gates look for it. The FP32 graph (119 MiB)
# stays in build/, pinned in export.json
python tools/detector/export_detector.py \
    --size small \
    --checkpoint build/detector-corpus/runs/small/checkpoint_best_total.pth
cp build/detector-corpus/export/small/detector-small_int8.onnx tools/recogniser-spike/models/
cp build/detector-corpus/export/small/export.json tools/detector/export.json
cp build/detector-corpus/runs/small/run.json tools/detector/run.json
```

- RF-DETR's ONNX export writes the **FP32 graph** (`detector-small.onnx`) and the **static int8
  graph** (`detector-small_int8.onnx`) derived from it, quantising matrix multiplies only.
- The int8 activation ranges are **calibrated on the twenty held-out deployment-domain
  photographs** — the owner's own boards, the corpus's measurement split, which the detector was
  never trained on and whose score floor was never tuned on. They are also 20 of the 27 boards the
  evaluation scores, so those rows are in-sample for the quantised graph (the spike's six are not);
  `fixtures.md` states that beside them. `export_detector.py` refuses a calibration set that is not
  those twenty, or that appears in the training splits.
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

**What the export produced** ([`export.json`](export.json), exported from
`checkpoint_best_total.pth`; the int8 graph is committed at
[`tools/recogniser-spike/models/detector-small_int8.onnx`](../recogniser-spike/models/detector-small_int8.onnx)):

| | Measured |
|---|---|
| int8 graph | **39,828,466 B** — 39.83 MB in the budget's decimal units (37.98 MiB), **171,534 B inside the 40,000,000 B budget**; SHA-256 `5bffbc81…c7f6df` |
| FP32 source graph | 124,993,703 B (124.99 MB / 119.2 MiB), SHA-256 `7fe3626a…322fd2` — recorded, not committed |
| Calibration | the **20 held-out photographs**, by board id and SHA-256 |
| Score floor | **0.55**, tuned on the validation split over the recipe's grid |
| Input / outputs | `input` `[1, 3, 512, 512]`; `dets` `[1, 300, 4]`, `labels` `[1, 300, 13]` |
| Read speed | ~200 ms a photograph on this machine's CPU, int8 through onnxruntime |

## The evaluation

```sh
python tools/detector/evaluate_detector.py \
    --onnx tools/recogniser-spike/models/detector-small_int8.onnx \
    --export-record tools/detector/export.json \
    --out tools/detector/fixtures.md --run-record tools/detector/run.json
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

The report's columns are `AccuracyReport.kt`'s nine — Board, Kind, Squares, Pieces, Empty, Unclear,
Wrong squares, Exactly right, Read — and the table itself is [`fixtures.md`](fixtures.md).

The owner's bar is reported beside the boards and on the owner's set, never a gate:

**The owner's bar:** at least 94% of squares right and no more than two wrong squares on any one board.

The report names the graph it replayed, its SHA-256 and the score floor. `--run-record` also
completes the run record with the report's rows.

The twenty held-out photographs are both the int8 graph's calibration set and 20 of the 27 boards
scored, so those rows are in-sample for the quantised graph and the spike's six are not;
[`fixtures.md`](fixtures.md) states that beside its rows.

**What the evaluation measured** ([`fixtures.md`](fixtures.md), the exported int8 graph, score floor
0.55, 27 boards):

| Set | Boards | Squares | Pieces | Empty | Exactly right | Worst board |
|---|---|---|---|---|---|---|
| the spike's six | 6 | 334/384 (87.0%) | 111/160 (69.4%) | 223/224 (99.6%) | 1 | `01-top-view.jpg`, 15 wrong |
| the owner's set | 21 | 1,221/1,344 (90.8%) | 298/411 (72.5%) | 923/933 (98.9%) | 0 | `owner-board-04`, 14 wrong |
| **all boards** | 27 | **1,555/1,728 (90.0%)** | **409/571 (71.6%)** | **1,146/1,157 (99.0%)** | 1 | `01-top-view.jpg`, 15 wrong |

Both sets sit **below the owner's bar** (94% of squares right, and at most two wrong squares on a
board): the worst board has 15 wrong squares. The report is a measurement, not a gate — the bar is
reported beside the boards, as it is in the app's own report. What the rows say is where the
detector stands: it finds the boards' empty squares at 99% and places pieces at about 72%, and the
remaining errors are piece names on squares it has found.

## What each run keeps, and what it does not

- **Kept:** the recipe and config (`config.json`), the probe record (`probe-record.json`), the run
  record (`run.json`: VRAM, training time, mAP, the export's pins, and the fixture report's rows),
  the int8 ONNX graph (`tools/recogniser-spike/models/detector-small_int8.onnx`) with the FP32 graph pinned by SHA-256 in
  `export.json`, the fixture report (`fixtures.md`), and the weight itself, pinned in
  `tools/recogniser-spike/model-pins.tsv` and recorded in the Licence notice (#68).
- **Not committed:** the training checkpoint (`*.pth`), the corpus photographs, the run's output
  directory. The FP32 ONNX graph is recorded by pin and size rather than committed: 119 MB of
  derivative the int8 graph is the shipped form of.
