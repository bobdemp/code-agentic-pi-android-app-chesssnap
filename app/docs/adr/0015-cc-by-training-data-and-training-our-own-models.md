# CC BY 4.0 training data is inside the envelope, and training our own models is in scope

ADR-0001's enumerated set is MIT, Apache-2.0, BSD or public domain, and it required no non-commercial
training data. Every candidate piece classifier the spike measured is *weight*-licensed MIT but *trained*
partly on CC BY 4.0 datasets (attribution-only, commercial use allowed, no NC clause). The owner has
ruled that **CC BY 4.0 training data is acceptable**: the hard prohibition ADR-0001 actually cared about
— no non-commercial data — is satisfied, and CC BY asks only for attribution, which the Licence notice
already exists to give.

The same ruling opens the door ADR-0001 had explicitly closed. "No training of our own is in scope" was
a consequence of the licence question, not a technical preference, so it goes: **training and fine-tuning
model weights for the Recogniser is in scope**, provided the tooling and the data are licensed as ADR-0001
requires. PyTorch/torchvision (BSD) training and ONNX export are in; Ultralytics, and therefore any YOLO
weights trained with it, remain out, because AGPL-3.0 covers models trained from scratch on our own data
too. Weights we train may ship with the app, and their provenance belongs in the Licence notice with the
datasets' CC BY attribution.

## Consequences

- The Licence notice gains the CC BY 4.0 datasets behind every shipped weight file, with author, source
  link and the CC BY 4.0 link, as the licence requires.
- Weights may now be committed to the repository or distributed with a build. Today's "weights are a
  build input and no build without them is armed" was a consequence of the unresolved ruling and is
  revisited separately; until then `syncRecogniserModels`, the SHA-256 pins and the release gate stay
  as they are. **(Revisited on 2026-12-14, by [ADR-0010's
  amendment](./0010-the-recogniser-is-opencv-and-two-onnx-models.md#amendment-2026-12-14-the-weights-are-committed-files-and-a-build-without-them-says-so):
  the weights are committed now, the pins and the release gate stay, and a debug APK that carries no
  weights fails the build instead of shipping.)**
- Provenance that is *undocumented* is not made acceptable by this ruling. The adopted piece classifier's
  model card names the author's own photos and photos shared in online chats with no per-image licence;
  that residual caveat stays recorded in the Licence notice, and replacing it with weights whose data is
  fully documented is a reason to prefer our own trained weights, not a licence problem this ADR can fix.
- The third-party project the brief points at (**Let-It-Chessify**, MIT code) is reusable as code with
  attribution, but its shipped weights are not: its corner and piece detectors are Ultralytics YOLOv8
  models (AGPL-3.0), and its two classifiers are trained on Chess.com's proprietary piece artwork. Copy
  the approach, never the weight files.
