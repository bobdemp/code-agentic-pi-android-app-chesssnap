## Model weights and training data

No model weights are committed to this repository. The real recogniser reads a photo with two ONNX
files (ADR-0010), and a build supplies them: `tools/recogniser-spike/fetch_models.sh` downloads the
published piece classifier and `export_occupancy_onnx.py` writes the occupancy export, both into
`tools/recogniser-spike/models/`; `syncRecogniserModels` copies them into the APK's `assets/models/`,
and `-Pchesssnap.models.dir=` points a build at them from anywhere else. A build without them answers
every Scan with `FakeBoardRecogniser`, which is what this repository builds unchanged, and
`assembleRelease` refuses to be built at all without them.

This section is the record [ADR-0001](../../app/docs/adr/0001-permissive-licences-only.md) asks for:
what the app reads with, what trained it, and what is ruled out. A weight file that is not recorded
here is not shippable, whatever its repository's top-level licence says. The files themselves are
pinned by SHA-256 in [`model-pins.tsv`](../../tools/recogniser-spike/model-pins.tsv), and the build refuses a file that does not
match its pin.

### What a weight file must satisfy

ADR-0001 allows MIT, Apache-2.0, BSD and public domain — nothing else: every dependency, weight file
and training dataset must be usable commercially, free of charge, and without publishing our source.
Provenance counts as much as the weight: **the licence of the data a model was trained on is part of
its licence**, so non-commercial training data rules the weights out even when the weight file itself
is permissively licensed.

### The adopted models

Measured in the spike (`tools/recogniser-spike`, #6); the composition and why it is these two is
recorded in [ADR-0010](../../app/docs/adr/0010-the-recogniser-is-opencv-and-two-onnx-models.md).

| Model | File, and its pin | Weight licence | Training data | Verdict |
| Occupancy: chesscog's `ResNet.pt`, release 0.1.0 of `georg-wolflein/chesscog` | `occupancy-classifier-int8.onnx`, SHA-256 `f9af3cc11829e4723cbb194b6ddd58abcaa8aadb7804c5755e596506930b635b`, exported by `tools/recogniser-spike/export_occupancy_onnx.py` (dynamic int8; its labels agree with the checkpoint on random tensors and on crops of the fixture photographs, as the script reports) | MIT | "Dataset of Rendered Chess Game State Images", synthetic Blender renders, OSF DOI [`10.17605/OSF.IO/XF3KA`](https://doi.org/10.17605/OSF.IO/XF3KA), **CC BY 4.0** | Clears the non-commercial prohibition. CC BY 4.0 is attribution-only, but it is not in ADR-0001's enumerated set: needs the owner's ruling |
| Piece: zochess's DINOv2-S classifier from `3v3r51nc3/zochess-piece-models` | `zochess-piece-classifier.onnx`, 25 MB int8, SHA-256 `1db5971897dfc826bfbc6c0359068469605314d6a3d974fe5e324da909e74b2e`, from [`classifier/piece_classifier.onnx`](https://huggingface.co/3v3r51nc3/zochess-piece-models/resolve/main/classifier/piece_classifier.onnx) | MIT as the model card states. The repository's top-level licence is the bundle `mit-and-agpl-3.0`, whose AGPL-3.0 part is its YOLO11 detector — that file is **not** used and does not ship | Five datasets (credited below) plus the author's own photographs and photographs shared in online chats, which state no licence; base model [`facebook/dinov2-small`](https://huggingface.co/facebook/dinov2-small), Apache-2.0, trained on LVD-142M, an undocumented web corpus | Clears the non-commercial prohibition. Four datasets are CC BY 4.0, outside ADR-0001's enumerated set, and the author's own and chat photographs are undocumented: needs the owner's ruling |

**Open item: the owner decides whether CC BY 4.0 training data is inside ADR-0001's envelope.** This
is the same question the spike raised and it is still unanswered, and no build can answer it: it is a
question for a person. What the build does enforce is that a release never ships a stand-in or a file
nobody pinned — `assembleRelease` refuses without both weights at their pinned hashes — and what this
notice records is what those weights are, what trained them and what is unresolved. Until the ruling
lands, arming a debug build for measurement is the only use the weights have. Do not decide that "CC BY
is close enough".

#### Attribution the training-data licences require

CC BY 4.0 is attribution-only, so shipping the zochess weights means crediting each dataset by name,
creator and source. The occupancy classifier's single dataset is credited in the table above.

| Dataset | Creator, as its page names it | Source | Licence |
| ChessRender360 | mmkoya | https://www.kaggle.com/datasets/mmkoya/chessrender360 | CC BY 4.0 |
| Fenit: Annotated Image Dataset for Fenit | Theo Harjanto, Vincent Oei, Dicky Susanto | https://data.mendeley.com/datasets/wpp9xnbcp6/1 | CC BY 4.0 |
| Chess Piece Detection | tannergi | https://www.kaggle.com/tannergi/chess-piece-detection | CC BY 4.0 |
| chess-recognition | robot-se5uj (a Roboflow workspace, no individual creator named) | https://universe.roboflow.com/robot-se5uj/chess-recognition-onsot | CC BY 4.0 |
| Chess Pieces | Joseph Nelson | https://universe.roboflow.com/joseph-nelson/chess-pieces-new | Public Domain |

The licence text each credit has to link is <https://creativecommons.org/licenses/by/4.0/>. Two gaps
are recorded rather than papered over, and both are part of the open item above: the model card names
no individual creator for the `chess-recognition` dataset, and the author's own photographs and the
photographs shared in online chats have no licence at all, so no attribution can be given for them.

### Ruled out

- **Ultralytics YOLOv5, v8, v11 and v26 — AGPL-3.0, including a model trained from scratch on your own
  data.** Every YOLO-derived chess model is out: distributing AGPL code with the app would require
  publishing our source, and closed commercial use would require a paid Ultralytics Enterprise licence.
  This rules out the YOLO11n detector shipped alongside the zochess classifier, so the Recogniser crops
  the board's squares itself and geometry stays OpenCV (Apache-2.0).
- **ChessReD — CC BY-NC-SA 4.0, non-commercial.** Weights trained on it are out whatever their
  repository says. chesscog's occupancy weights are trained on synthetic renders; ChessReD is only that
  project's evaluation set, which is what keeps them clear of this rule.
- **Research-only, non-commercial, or unlicensed weights**, and any weight whose training data cannot be
  named.

### Before adding a weight file

1. Establish the weight file's licence and the licence of its training data, with a link to each.
2. Ask the owner when either falls outside ADR-0001's enumerated set. Do not decide that "CC BY is
   close enough".
3. Record the file, its licence, its training data and their sources in this section, and credit CC BY
   datasets the way that licence requires: dataset name, creator, source link, licence link.
4. Add its SHA-256 to [`model-pins.tsv`](../../tools/recogniser-spike/model-pins.tsv), which is what the build checks it against.
