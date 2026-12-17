# The detector's training recipe, GPU runbook and evaluation

The whole-board piece detector ([#62](https://github.com/bobdemp/code-agentic-pi-android-app-chesssnap/issues/62))
is trained, exported and measured with the tooling here. It answers the twelve pieces as objects on
the photo, one class each, with no occupancy stage that can veto a name.

**Nothing here trains the detector when the tests or the tools documented in issue #66 run.** The
training run is [issue #67](https://github.com/bobdemp/code-agentic-pi-android-app-chesssnap/issues/67);
this tooling is the recipe that run follows, the memory probe it starts with, the record of what the
probe measured on the owner's 4 GB GPU, the export that turns its checkpoint into the int8 ONNX file
the app ships, and the evaluation that replays an exported file through the fixture report's own
columns.

- **[`RUNBOOK.md`](RUNBOOK.md)** — the GPU runbook: the probe, the memory measures, what actually
  happened on the owner's GPU, the fallback, the training and export commands, and the metrics a run
  records.
- **[`config.json`](config.json)** — the recipe: the twelve classes in the app's slot order, the
  background slot, RF-DETR Small 512 and Nano 384, the probe's settings, the fine-tune's
  hyperparameters, the metrics, the export's guarantees and the threshold grid.
- **[`probe-record.json`](probe-record.json)** — what the probe measured on the owner's GTX 1650 Ti.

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
| Augmentation | the corpus config's seven: `light`, `contrast`, `shadow`, `blur`, `jpeg`, `perspective`, `scale`, read from `tools/detector-corpus/config.json` and passed to RF-DETR as an Albumentations `aug_config` list |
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
| `RUNBOOK.md` | the GPU runbook, including what the probe measured and what it decided |
| `probe-record.json` | what actually happened when the probe ran on the owner's 4 GB GPU |
| `run_probe.py` | runs the memory probe and writes the probe record — it trains nothing |
| `train_detector.py` | the training recipe (issue #67 runs it) |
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
    --onnx <exported int8 onnx> --export-record <export.json>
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
  the held-out readings' `recogniser` outline), the box's bottom-centre, the centre fallback at an
  edge, two boxes in one square leaving the higher score and a quarter of its confidence (Unclear),
  an empty square at confidence 1.0 — `DetectionPlacement.kt`'s rules.
- **Report.** The same nine columns as `AccuracyReport.kt`, the same `n/n (pct%)` cells, the same
  summary, worst-board line and owner's bar as reported lines, and the owner's set in its own
  section.

## What this does not do

- **It does not train.** The run is issue #67; the probe is the only thing that touches the GPU
  here, and it runs synthetic probe steps without reading a photograph or training an epoch.
- **It does not wire the detector into the app.** The Recogniser still reads with the two
  classifiers it ships; the switch is issue #68.
- **It does not audit provenance.** The corpus's sources are taken at their published licences
  ([`tools/detector-corpus`](../detector-corpus/README.md)).
- **It does not gate on the owner's bar.** The bar is reported beside the boards, as in the app's
  fixture report.
