## Model weights and training data

The real recogniser reads a photo with two ONNX files (ADR-0010), and **both are committed** at
`tools/recogniser-spike/models/`. `syncRecogniserModels` checks each against its SHA-256 pin in
[`model-pins.tsv`](../../tools/recogniser-spike/model-pins.tsv) and copies both into every variant's
`assets/models/`, so a fresh clone's debug build and the release the owner installs are armed by
construction: `requireArmedDebugApk` reads the packaged debug APK and fails a build that does not carry
both files, `assembleRelease` refuses to be made without them, and `-Pchesssnap.models.dir=` points a
build at a directory of the same pinned files from anywhere else.

A build that carries no weights — a checkout whose committed files were lost, or one pointed at a
directory that has none — still answers every Scan, with `FakeBoardRecogniser`'s scripted board, and
Confirm now says on screen that the board is a stand-in rather than a read. A mis-provisioned APK is
therefore visible to whoever installs it, and cannot be mistaken for a recogniser that reads nothing.

This section is the record [ADR-0001](../../app/docs/adr/0001-permissive-licences-only.md) asks for:
what the app reads with, what trained it, and what is ruled out. A weight file that is not recorded
here is not shippable, whatever its repository's top-level licence says. The files themselves are
pinned by SHA-256 in [`model-pins.tsv`](../../tools/recogniser-spike/model-pins.tsv), and the build
refuses a file that does not match its pin.

### What a weight file must satisfy

ADR-0001, as amended by [ADR-0015](../../app/docs/adr/0015-cc-by-training-data-and-training-our-own-models.md),
allows MIT, Apache-2.0, BSD, public domain and CC BY 4.0 training data — nothing else: every
dependency, weight file and training dataset must be usable commercially, free of charge, and without
publishing our source. Provenance counts as much as the weight: **the licence of the data a model was
trained on is part of its licence**, so non-commercial training data rules the weights out even when
the weight file itself is permissively licensed, and CC BY 4.0 is admissible only with the attribution
its training data requires.

### The adopted models

Measured in the spike (`tools/recogniser-spike`, #6); the composition and why it is these two is
recorded in [ADR-0010](../../app/docs/adr/0010-the-recogniser-is-opencv-and-two-onnx-models.md).

| Model | File, and its pin | Weight licence | Training data | Verdict |
| Occupancy: chesscog's `ResNet.pt`, release 0.1.0 of `georg-wolflein/chesscog` | `occupancy-classifier-int8.onnx`, SHA-256 `f9af3cc11829e4723cbb194b6ddd58abcaa8aadb7804c5755e596506930b635b`, exported by `tools/recogniser-spike/export_occupancy_onnx.py` from [`occupancy_classifier.zip`](https://github.com/georg-wolflein/chesscog/releases/download/0.1.0/occupancy_classifier.zip) (dynamic int8; its labels agree with the checkpoint on random tensors and on crops of the fixture photographs, as the script reports) | MIT | "Dataset of Rendered Chess Game State Images", synthetic Blender renders, OSF DOI [`10.17605/OSF.IO/XF3KA`](https://doi.org/10.17605/OSF.IO/XF3KA), **CC BY 4.0** | Ships: MIT weights, and the owner's ruling admits CC BY 4.0 training data with the attribution below |
| Piece: zochess's DINOv2-S classifier from `3v3r51nc3/zochess-piece-models` | `zochess-piece-classifier.onnx`, 25 MB int8, SHA-256 `1db5971897dfc826bfbc6c0359068469605314d6a3d974fe5e324da909e74b2e`, from [`classifier/piece_classifier.onnx`](https://huggingface.co/3v3r51nc3/zochess-piece-models/resolve/main/classifier/piece_classifier.onnx) | MIT as the model card states. The repository's top-level licence is the bundle `mit-and-agpl-3.0`, whose AGPL-3.0 part is its YOLO11 detector — that file is **not** used and does not ship | Five datasets (credited below) plus the author's own photographs and photographs shared in online chats, which state no licence; base model [`facebook/dinov2-small`](https://huggingface.co/facebook/dinov2-small), Apache-2.0, trained on LVD-142M, an undocumented web corpus | Ships: MIT weights, four CC BY 4.0 datasets and one public-domain set carry the attribution below; the author's own and chat photographs stay an undocumented caveat, recorded rather than papered over |

**The ruling: CC BY 4.0 training data is inside ADR-0001's envelope**
([ADR-0015](../../app/docs/adr/0015-cc-by-training-data-and-training-our-own-models.md)). What ADR-0001
actually prohibited was non-commercial data, and CC BY 4.0 has no non-commercial clause: it asks for
attribution, which this notice gives, dataset by dataset, below. That ruling is what makes these two
files shippable and lets them ship in every build rather than only in a debug build armed by hand.

**The caveat that remains** is not a licence problem ADR-0015 can settle. The piece classifier's model
card names the author's own photographs and photographs shared in online chats, with no per-image
licence, so no attribution can be given for that part of its training data. It is recorded here rather
than resolved: replacing that classifier with weights whose data is fully documented — including ones
we train ourselves, which ADR-0015 puts in scope — is the way to close it.

#### Attribution the training-data licences require

CC BY 4.0 is attribution-only, so shipping the zochess weights means crediting each dataset by name,
creator and source. The occupancy classifier's single dataset is credited in the table above.

| Dataset | Creator, as its page names it | Source | Licence |
| ChessRender360 | mmkoya | https://www.kaggle.com/datasets/mmkoya/chessrender360 | CC BY 4.0 |
| Fenit: Annotated Image Dataset for Fenit | Theo Harjanto, Vincent Oei, Dicky Susanto | https://data.mendeley.com/datasets/wpp9xnbcp6/1 | CC BY 4.0 |
| Chess Piece Detection | tannergi | https://www.kaggle.com/datasets/tannergi/chess-piece-detection | CC BY 4.0 |
| chess-recognition | robot-se5uj (a Roboflow workspace, no individual creator named) | https://universe.roboflow.com/robot-se5uj/chess-recognition-onsot | CC BY 4.0 |
| Chess Pieces | Joseph Nelson | https://universe.roboflow.com/joseph-nelson/chess-pieces-new | Public Domain |

Every CC BY 4.0 item above is licensed under the [Creative Commons Attribution 4.0 International
licence](https://creativecommons.org/licenses/by/4.0/), and that link is the licence text each credit
gives. One gap is recorded rather than filled: the model card names no individual creator for the
`chess-recognition` dataset, so it is credited by the workspace its page names.

CC BY 4.0 also asks that a change to the licensed material be indicated. The piece classifier ships as
its publisher's own int8 ONNX file, unmodified; the occupancy file is chesscog's `ResNet.pt` checkpoint
exported to ONNX and dynamically quantised to int8 by
`tools/recogniser-spike/export_occupancy_onnx.py`, and its labels were checked against the checkpoint.
That export is the one change either file has been through.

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
2. Ask the owner when either falls outside the envelope this notice states. Do not decide that "CC BY is
   close enough".
3. Record the file, its licence, its training data and their sources in this section, and credit CC BY
   datasets the way that licence requires: dataset name, creator, source link, licence link.
4. Add its SHA-256 to [`model-pins.tsv`](../../tools/recogniser-spike/model-pins.tsv), which is what the
   build checks it against, and commit the file itself: a pin without the file ships nothing.
