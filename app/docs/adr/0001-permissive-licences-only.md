# Permissive licences only, and no non-commercial training data

> **Amended by [ADR-0015](./0015-cc-by-training-data-and-training-our-own-models.md).** CC BY 4.0 training
data is now inside the envelope, and training or fine-tuning our own weights is in scope. The hard
prohibition below — no non-commercial data, and no AGPL-derived weights such as YOLO's — still stands.

Every dependency, model weight file and training dataset the app ships or derives from must be usable commercially, free of charge, and without publishing our source: MIT, Apache-2.0, BSD or public domain. The app's own source stays Apache-2.0.

This rules out more than it looks. **Ultralytics YOLOv5/v8/11/26 are AGPL-3.0 — including models trained from scratch on your own data** — so every YOLO-derived chess model is out; distributing AGPL code with the app would require publishing our source, and closed commercial use requires a paid Enterprise licence. **ChessReD**, the real-photo chess dataset whose accuracy figures every recogniser paper quotes, is **CC BY-NC-SA 4.0 (non-commercial)**, so weights trained on it are out too, whatever their repository says.

## Consequences

- The Recogniser is composed from permissively licensed parts: OpenCV (Apache-2.0) for board and grid geometry, plus an existing MIT piece classifier. No training of our own is in scope, so the classifier must be adopted as published.
- A model's licence claim is not enough: a spike must check each weight file's provenance (training data included) and the result belongs in the Licence notice.
- If no permissive classifier reads Fixture boards well enough, the owner is asked before anything in this ADR changes — the fallbacks (buy an Ultralytics licence, or relicense the app AGPL-3.0) both reverse a decision the owner made deliberately.
