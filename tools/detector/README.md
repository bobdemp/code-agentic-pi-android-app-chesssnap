# The detector's training recipe, GPU runbook and evaluation

The whole-board piece detector ([#62](https://github.com/bobdemp/code-agentic-pi-android-app-chesssnap/issues/62))
is trained, exported and measured with the tooling here. It answers the twelve pieces as objects on
the photo, one class each, with no occupancy stage that can veto a name.

**The detector is trained, and the app reads with it.** The run is
[issue #67](https://github.com/bobdemp/code-agentic-pi-android-app-chesssnap/issues/67) and it ran on
the owner's 4 GB GPU: the int8 ONNX graph the app ships ([#68](https://github.com/bobdemp/code-agentic-pi-android-app-chesssnap/issues/68))
is committed at [`tools/recogniser-spike/models/detector-small_int8.onnx`](../recogniser-spike/models/detector-small_int8.onnx),
pinned in [`tools/recogniser-spike/model-pins.tsv`](../recogniser-spike/model-pins.tsv), with the
numbers that justify it in [`run.json`](run.json), [`export.json`](export.json) and
[`fixtures.md`](fixtures.md). This
tooling is the recipe the run follows, the memory probe it starts with, the record of what the probe
measured, the export that turns its checkpoint into the int8 file, and the evaluation that replays
exported files through the fixture report's own columns. **Nothing here trains when the tests run.**

- **[`RUNBOOK.md`](RUNBOOK.md)** — the GPU runbook: the probe, the memory measures, what actually
  happened on the owner's GPU, the fallback, the training and export commands, and the metrics a run
  records.
- **[`config.json`](config.json)** — the recipe: the twelve classes in the app's slot order, the
  background slot, RF-DETR Small 512 and Nano 384, the probe's settings, the fine-tune's
  hyperparameters, the metrics, the export's guarantees and the threshold grid.
- **[`probe-record.json`](probe-record.json)** — what the probe measured on the owner's GTX 1650 Ti.
- **[`run.json`](run.json)** — the run record: VRAM, training time, validation mAP, the export's pins
  and the fixture report's rows.
- **[`fixtures.md`](fixtures.md)** — the exported graph replayed through the fixture report, in
  `AccuracyReport.kt`'s own columns.

**What the run produced**, in three lines: RF-DETR Small at 512, 30 epochs, fp32, micro-batch 2 ×
accumulation 8 (effective batch 16) — **1,689 MiB peak VRAM**, **6 h 27 min**, validation
**mAP_50_95 0.8945 / mAP_50 0.9982**; exported to a **39,828,466 B int8 ONNX** graph (171,534 B
inside the 40,000,000 B budget) whose FP32 source is pinned in `export.json`, calibrated on the twenty
held-out photographs, score floor **0.55**; and
measured on the 27 fixture boards at **1,555/1,728 (90.0%) squares right** (the owner's 21 at 90.8%)
— below the owner's bar, reported and not gated.

## The detector and its licence

**RF-DETR** (`rfdetr==1.13.2`), **Apache-2.0**, from
[`roboflow/rf-detr`](https://github.com/roboflow/rf-detr). No Ultralytics code, no YOLO weights, no
AGPL-3.0 anything: ADR-0015 rules every one of them out, and `detector/config.py` refuses a recipe
whose model code or size class names either. The fine-tune starts from RF-DETR's published
Apache-2.0 COCO checkpoint, and the app ships the int8 ONNX export of our own fine-tune.

| | What the recipe states |
|---|---|
| Classes | **exactly the twelve pieces**, slot 0 to slot 11, in the app's own order (`DetectorClasses.PIECES`): `white-pawn`, `white-knight`, `white-bishop`, `white-rook`, `white-queen`, `white-king`, `black-pawn`, `black-knight`, `black-bishop`, `black-rook`, `black-queen`, `black-king` |
| Background | slot **12**, the one RF-DETR allocates beyond the classes; a detection is never named it |
| Target size | **RF-DETR Small at 512×512** |
| Fallback size | **RF-DETR Nano at 384×384**, only if Small cannot be fine-tuned in 4 GB |
| Dataset | the twelve-class corpus built by [`tools/detector-corpus`](../detector-corpus/README.md) |
| Augmentation | the corpus config's seven: `light`, `contrast`, `shadow`, `blur`, `jpeg`, `perspective`, `scale`, read from `tools/detector-corpus/config.json` and passed to RF-DETR as an Albumentations `aug_config` dict — `light` and `contrast` are both a `RandomBrightnessContrast`, so they ride in a `Sequential` container at `p` 1.0 and keep their own probabilities |
| Precision | **fp32** (`amp_dtype: fp32`): the owner's GTX 1650 Ti has no tensor cores, and fp16 autocast measured 3.6× slower there (3.75 s against 1.03 s per batch-4 step at 512) |
| Dataset layout | **`roboflow`** — the layout the corpus builder writes (`train/`, `valid/`, `_annotations.coco.json`), which is what RF-DETR's `roboflow` builder reads |
| Effective batch | **16**, reached by accumulating gradients over the micro-batch the probe settles on (micro-batch 2 → 8 accumulation steps) |
| Metrics recorded | **VRAM**, **training time**, **mAP** (`mAP_50_95`, `mAP_50`), and the **fixture report's own columns** |
| Export | **int8 ONNX**, its **FP32 graph recorded** as its source, calibrated on the **twenty held-out deployment-domain photographs**, at most 40 MB |
| Score floor | tuned on the corpus's validation split over the recipe's threshold grid, recorded with the export — never fixed a priori |

The class order is not a detail: the corpus's COCO category ids are 0…11 in this order, so a
category id *is* a class slot; a detector trained with the pieces in another order names every piece
wrongly and looks confident while doing it. `tests/test_config.py` holds the config, the corpus
config and `PieceDetector.kt`'s `DetectorClasses.PIECES` to the same order.

## What is in this directory

| Path | What it is |
|---|---|
| `config.json` | the recipe, as config |
| `RUNBOOK.md` | the GPU runbook, including what the probe measured and what the run produced |
| `probe-record.json` | what actually happened when the probe ran on the owner's 4 GB GPU |
| `run.json` | the run record: VRAM, training time, mAP, the export's pins, the fixture report's rows |
| `export.json` | the export record: the FP32 graph the int8 graph came from, the calibration set, the score floor |
| `fixtures.md` | the exported graph replayed through the fixture report, in the app's own columns |
| `run_probe.py` | runs the memory probe and writes the probe record — it trains nothing |
| `train_detector.py` | the training recipe — the command issue #67 ran |
| `export_detector.py` | exports the checkpoint to FP32 + int8 ONNX, calibrated on the held-out photographs, and tunes the score floor on the validation split |
| `evaluate_detector.py` | replays an exported ONNX file through the fixture report, in its own columns |
| `detector/config.py` | loads and validates the recipe: the twelve classes, the RF-DETR licence, the sizes, the metrics, the export's guarantees |
| `detector/records.py` | reads a JSON record with a refusal that names the file |
| `detector/recipe.py` | the corpus's augmentation as RF-DETR reads it, the train kwargs, and the run and export records' shape |
| `detector/probe.py` | the probe ladder, its decision, its record, and the one function that touches CUDA |
| `detector/export.py` | the calibration set (held-out photographs, pinned by bytes) and the export's record |
| `detector/evaluate.py` | the decode, the placement, the scoring, the report in `AccuracyReport.kt`'s columns, and the fixture boards |
| `tests/` | the tooling's tests: standard library only, no GPU, no network, no image decoded |

## Run it

The recipes' commands are in [`RUNBOOK.md`](RUNBOOK.md). The tests need nothing installed:

```sh
python3 -m unittest discover -s tools/detector/tests
```

The probe, the training run, the export and the evaluation need the Python environment the runbook
builds under `tools/detector/.venv` (gitignored): PyTorch with CUDA, `rfdetr[train,onnx,augment]`,
`onnxruntime`, `pillow` and `numpy`.

```sh
tools/detector/.venv/bin/python tools/detector/run_probe.py
tools/detector/.venv/bin/python tools/detector/train_detector.py            # issue #67
tools/detector/.venv/bin/python tools/detector/export_detector.py --checkpoint <best checkpoint>
tools/detector/.venv/bin/python tools/detector/evaluate_detector.py \
    --onnx tools/recogniser-spike/models/detector-small_int8.onnx \
    --export-record tools/detector/export.json \
    --out tools/detector/fixtures.md --run-record tools/detector/run.json
```

## The evaluation's columns

`evaluate_detector.py` scores every fixture board — the spike's six photographs, the owner's board
and the twenty held out (`my_example_pics/`) — by the app's own arithmetic:

- **Input.** The decoded photo resized to the graph's input with PIL's bilinear filter, `[0, 1]`,
  ImageNet mean/std, channels first — the tensor `DetectorInput.kt` builds.
- **Decode.** The two answers matched by name (`dets`, `labels`), per-class sigmoid, the background
  slot dropped, the tuned score floor applied, normalised centre-format boxes converted to the
  photo's pixels, no NMS — the decode `PieceDetector.kt` performs.
- **Placement.** The Outline's homography (the spike's recorded outline, the owner's Adjust outline,
  the held-out readings' `quad` grid), the box's bottom-centre, the centre fallback at an
  edge, two boxes in one square leaving the higher score and a quarter of its confidence (Unclear),
  an empty square at confidence 1.0 — `DetectionPlacement.kt`'s rules.
- **Report.** The same nine columns as `AccuracyReport.kt`, the same `n/n (pct%)` cells, the same
  summary, worst-board line and owner's bar as reported lines, and the owner's set in its own
  section.

**The outline differs from the app's on the six spike photographs.** The app reads a photograph with the
outline its corner model proposes and refines; the evaluation places through the outline the spike
recorded, because it has no corner model in the loop. A seeded refinement settles a board's near edge a
fraction of a percent inside the classical fit, and a piece standing on that edge is a square the
placement can put a rank in: `03-perfil-view-6.jpg` reads 56 here and 53 in the app's own report
(`app/build/recogniser/fixtures.md`, written by `RealBoardRecogniserTest`), whose floors are the lowest
row the app has been measured to read rather than one machine's (ADR-0021). Read the two side by side as
two measurements of the same graph, not as a discrepancy.

## What this does not do

- **The tests do not train, and neither does the probe.** The run was issue #67's, done once on the
  owner's GPU; the probe runs synthetic steps without reading a photograph or training an epoch, and
  the test suite touches no GPU and no image.
- **It does not wire the detector into the app.** The app's Recogniser reads with the committed
  graph (`PieceDetector`, `DetectionPlacement`); what runs here is the recipe that produced that file
  and the evaluation that scores it.
- **It does not audit provenance.** The corpus's sources are taken at their published licences
  ([`tools/detector-corpus`](../detector-corpus/README.md)).
- **It does not gate on the owner's bar.** The bar is reported beside the boards, as in the app's
  fixture report.
