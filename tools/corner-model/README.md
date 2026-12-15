# The corner model

The Recogniser's corner model: four board corners and a confidence from a photo, trained rather than
tuned, consulted before the classical detector and falling back to it when unsure (ADR-0019).

It exists because durable geometry can tell that a grid is a chessboard but not which quadrilateral in a
photo is the playing surface. A model trained on boards learns the difference.

## What it is trained on

Only the six committed spike fixture photographs under `tools/recogniser-spike/fixtures/`, and only
through synthetic perspective warps generated from them by `train.py`. Each sample is a homography onto a
plausible target outline, labelled with the corners the warp moved the board's own corners to, plus colour,
blur, noise and JPEG variation. A fraction are crops away from the board, labelled as no board. The
photographs are CC0 1.0; the warps are ours. No third-party chess artwork, no owner fixture (the owner's
photograph is measurement-only, ADR-0018), and no Ultralytics/YOLO code or weights are used.

## Train it

The environment is Python 3.12. Training and ONNX export use PyTorch/torchvision; OpenCV, Pillow and
numpy only generate the synthetic warps and read the photographs — no other model framework, and no
Ultralytics or YOLO code or weights.

```sh
python3 -m venv tools/corner-model/.venv
. tools/corner-model/.venv/bin/activate
uv pip install -r tools/corner-model/requirements.txt
python tools/corner-model/train.py --samples 10000 --epochs 35
```

`train.py` writes the checkpoint to `tools/corner-model/corner-model.pt` (ignored), the ONNX file to
`tools/recogniser-spike/models/corner-model.onnx` (committed), and prints the model's corner error and
confidence on each un-warped fixture. It is deterministic for a fixed seed, but the model file is still a
deliberate artefact: regenerating it means updating its SHA-256 in
`tools/recogniser-spike/model-pins.tsv` and the Licence notice, as for any weight file.

The model's input is 128×128 RGB, resized the way `PilResize` resizes classifier inputs and scaled to
`[0,1]`. Its output is eight corner coordinates followed by a confidence. The app's preprocessing is in
`CornerModel.kt`; if the training preprocessing changes, that file changes with it.
