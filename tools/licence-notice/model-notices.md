## Model weights and training data

No model weights ship in this build. Until the real recogniser lands behind the
`BoardRecogniser` seam (ADR-0005), every Scan is answered by `FakeBoardRecogniser`, so the APK
contains code and not model files. This section is the record [ADR-0001](../../app/docs/adr/0001-permissive-licences-only.md)
asks for, and it is kept for the build where weights do ship: what a weight file must satisfy
before it may be added, what has been audited, and what is ruled out. A weight file that is not
recorded here is not shippable, whatever its repository's top-level licence says.

### What a weight file must satisfy

ADR-0001 allows MIT, Apache-2.0, BSD and public domain — nothing else: every dependency, weight
file and training dataset must be usable commercially, free of charge, and without publishing our
source. Provenance counts as much as the weight: **the licence of the data a model was trained on
is part of its licence**, so non-commercial training data rules the weights out even when the
weight file itself is permissively licensed.

### Audited candidates, measured in the spike (`tools/recogniser-spike`)

Neither ships yet. The measurements and the full provenance notes are in
[`tools/recogniser-spike/README.md`](../../tools/recogniser-spike/README.md).

| Model | Weight licence | Training data | Verdict |
| --- | --- | --- | --- |
| zochess DINOv2-S piece classifier, `classifier/piece_classifier.onnx`, 25 MB int8, from `3v3r51nc3/zochess-piece-models` | MIT as the model card states; the repository's top-level licence is the bundle `mit-and-agpl-3.0`, whose AGPL part is its detector | ChessRender360 (CC BY 4.0), Fenit (CC BY 4.0), Kaggle "Chess Piece Detection" (CC BY 4.0), Roboflow "chess-recognition" (CC BY 4.0), Roboflow "Chess Pieces" (public domain), and the author's own photographs and photographs shared in online chats, with no stated licence. Base model `facebook/dinov2-small` is Apache-2.0, trained on LVD-142M, an undocumented web corpus | Clears the non-commercial prohibition; four datasets are CC BY 4.0, which is attribution-only but is not in ADR-0001's enumerated set, and the chat photographs are undocumented. Needs the owner's ruling before it ships |
| chesscog piece and occupancy classifiers, `InceptionV3.pt` and `ResNet.pt` from release 0.1.0, from `georg-wolflein/chesscog` | MIT | Synthetic Blender renders, "Dataset of Rendered Chess Game State Images", CC BY 4.0, OSF DOI `10.17605/OSF.IO/XF3KA` | Same CC BY 4.0 question as zochess, with fully documented training data and none of the undocumented photographs |

Open item: the owner decides whether CC BY 4.0 training data is inside ADR-0001's envelope. Until
that is answered, no weight file from either candidate enters a build.

### Ruled out

- **Ultralytics YOLOv5, v8, v11 and v26 — AGPL-3.0, including a model trained from scratch on your
  own data.** Every YOLO-derived chess model is out: distributing AGPL code with the app would
  require publishing our source, and closed commercial use would require a paid Ultralytics
  Enterprise licence. This rules out the YOLO11n detector bundled with zochess's own models, so
  geometry stays OpenCV (Apache-2.0).
- **ChessReD — CC BY-NC-SA 4.0, non-commercial.** Weights trained on it are out whatever their
  repository says. The chesscog weights above are trained on synthetic renders; ChessReD is only
  that project's evaluation set, which is what keeps them clear of this rule.
- **Research-only, non-commercial, or unlicensed weights**, and any weight whose training data
  cannot be named.

### Before adding a weight file

1. Establish the weight file's licence and the licence of its training data, with a link to each.
2. Ask the owner when either falls outside ADR-0001's enumerated set. Do not decide that "CC BY is
   close enough".
3. Record the file, its licence, its training data and their sources in this section, and credit
   CC BY datasets the way that licence requires: dataset name, author, source link, licence link.
4. Only then add it to the build.
