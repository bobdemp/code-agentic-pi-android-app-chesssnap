# Recogniser spike: fixture boards, geometry and the two classifiers

This is the measured spike for issue **#6** (`05 · Fixture boards and the recogniser spike,
measured`), part of #1. It answers one question — *which permissively licensed classifier
should the Recogniser adopt, and how well does it read real photographs?* — with numbers, a
pinned geometry decision, a licence verdict, and a recommendation.

**It is a reported spike, never a build gate.** No accuracy number here fails a build.

Summary of the result:

| | zochess (DINOv2-S, MIT) | chesscog (InceptionV3, MIT) |
|---|---|---|
| Per-square accuracy, 6 fixtures | **346/384 (90.1%)** | 257/384 (66.9%) |
| Pieces named correctly | **127/160 (79.4%)** | 38/160 (23.8%) |
| Boards read exactly | 1/6 (the empty board) | 1/6 (the empty board) |
| Median per-scan read, CPU | **1356 ms** | 1984 ms |
| 32 piece crops, CPU | **1209 ms** | 1887 ms |
| Weight file | 25 MB int8 ONNX | 98 MB PyTorch |

**Recommendation: adopt the zochess classifier, keep chesscog's MIT occupancy classifier as
the occupancy stage, and use OpenCV for geometry. Do not ship zochess's detector (AGPL-3.0).
Both candidates' training data is CC BY 4.0, which is commercial and attribution-only but
is *not* in ADR-0001's enumerated list (MIT, Apache-2.0, BSD, public domain); that needs the
owner's ruling before shipping.** Details in [Licence verdict](#licence-verdict) and
[Recommendation](#recommendation).

## What is in this directory

| Path | What it is |
|---|---|
| `fixtures/` | Six photographs of real boards with known Positions. |
| `manifest.json` | Each fixture's expected FEN, orientation, source, author and licence. |
| `geometry.py` | OpenCV board detection, corner/grid refinement, perspective warp, 64 squares. |
| `classifiers.py` | The two candidate classifiers, loaded and preprocessed as published. |
| `run_spike.py` | The harness: fixtures in, seam-shaped results and accuracy/latency out. |
| `predictions.json` | The recorded run, replayed by the Kotlin seam harness. |
| `measurements.md` | The generated accuracy, latency and detection tables (adaptive crop). |
| `measurements-square-crop.md` | The same run with the square-only crop baseline (see the pin). |
| `fetch_models.sh` | One-time model download with checksums. Nothing is downloaded at run time. |
| `requirements.txt` | The pinned Python environment. |

The Kotlin side of the harness is
[`app/src/test/java/com/chesssnap/recognition/SpikeHarnessTest.kt`](../../app/src/test/java/com/chesssnap/recognition/SpikeHarnessTest.kt).
It feeds each photo's `Scan` to a `BoardRecogniser`, takes the `RecognitionResult.BoardRead`,
and scores it against the fixture FEN with `chess-core`. It asserts only the shape of the
recorded results and prints/writes the table; it never asserts accuracy. It needs no model,
Python or network, so it runs in the normal JVM suite. If `predictions.json` is absent it is
skipped.

## The port that shipped (#7)

The pipeline below no longer only exists in Python. [ADR-0010](../../app/docs/adr/0010-the-recogniser-is-opencv-and-two-onnx-models.md)
records what shipped behind the seam: a Kotlin/OpenCV port of `geometry.py` (the same downscale,
proposals, nine-line fit, phase search, canvas and crops), zochess's ONNX piece classifier, and
chesscog's occupancy classifier exported to ONNX by [`export_occupancy_onnx.py`](export_occupancy_onnx.py).
PIL's bilinear resize is ported rather than approximated, so the classifier input is the bytes
this spike measured.

What the port reads, measured by
[`RealBoardRecogniserTest`](../../app/src/test/java/com/chesssnap/recognition/RealBoardRecogniserTest.kt)
on a JVM with the desktop builds of the same natives the app ships, and by
[`RealBoardRecogniserDeviceTest`](../../app/src/androidTest/java/com/chesssnap/recognition/RealBoardRecogniserDeviceTest.kt)
on an x86_64 emulator:

| | This spike (Python, OpenCV 5.1) | The port (JVM) | The port (emulator) |
| Per-square accuracy, 6 fixtures | 346/384 (90.1%) | **349/384 (90.9%)** | 348/384 (90.6%) |
| Pieces named correctly | 127/160 (79.4%) | **130/160 (81.3%)** | 129/160 (80.6%) |
| Empty squares | 219/224 (97.8%) | 219/224 (97.8%) | 219/224 (97.8%) |
| Median scan | 3027 ms | 3139 ms | 10241 ms |

The two readings agree fixture by fixture as well; the port is a square better on two of them, which
is what an int8 occupancy export and a different OpenCV release are worth. The emulator is three times
slower per scan than the CPU the spike ran on and does not meet the latency the spike accepted: its int8
kernels get no vector acceleration, and the occupancy export measures 4× faster as fp32 than as int8
there, so the quantisation choice needs an ARM phone before it is settled. That is recorded in ADR-0010
as the follow-up that matters most.

The weight files the app ships are committed here, in `models/`, and pinned by SHA-256 in
[`model-pins.tsv`](model-pins.tsv): the build copies them into every APK, and the Licence notice records
their provenance and the CC BY 4.0 attribution behind the adopted classifiers' training data. The third
file, `corner-model.onnx`, is our own model trained by
[`tools/corner-model/train.py`](../corner-model/README.md) from perspective warps of these fixtures
(ADR-0019); it is pinned in the same file. The rest of `models/` — the
PyTorch checkpoints and the full-precision occupancy export, 166 MB between them — is not committed and
never ships. `export_occupancy_onnx.py` is run with:

```bash
uv run --python 3.12 --with torch --with torchvision --with onnx --with onnxscript \
    --with onnxruntime --with numpy --with pillow python export_occupancy_onnx.py
```

It prints how far each export's labels drift from the checkpoint, on random tensors and on tiles of the
fixture photographs: 100% agreement on both, on the export that shipped. Regenerating it changes its
SHA-256, so update `model-pins.tsv` deliberately when you do.

## Run it

`curl` and `unzip` are needed once, by `fetch_models.sh`.

```bash
cd tools/recogniser-spike

# One-time: a Python environment with OpenCV, ONNX Runtime, python-chess, torch.
uv venv .venv
uv pip install --python .venv/bin/python -r requirements.txt   # see the CPU torch index there

# One-time: fetch the two published weight files (checksums are verified).
./fetch_models.sh

# The spike itself: no network, no training, no cloud service.
.venv/bin/python run_spike.py

# The seam-level report (optional; predictions.json is committed):
cd ../..
./gradlew :app:testDebugUnitTest --tests 'com.chesssnap.recognition.SpikeHarnessTest'
```

`run_spike.py` writes `predictions.json` and `measurements.md`. `fetch_models.sh` downloads
the published files once; the harness itself only reads local files. Nothing is trained or
fine-tuned, and no cloud service is involved.

## The fixtures

All six are CC0 1.0 photographs from Wikimedia Commons by **Wilfredo Rodríguez (Wilfredor)**
(the Rio Staunton No. 6 set on a Wegiel board). The committed files are the 1280 px Wikimedia
thumbnails, byte for byte; `manifest.json` records the file page, the original, the exact
thumbnail URL, the SHA-256 of the committed bytes, the author and the licence.
`fixtures/contact-sheet.jpg` shows the six warped boards for checking a FEN by eye. Only
piece placement is scored: a photograph cannot show side to move, castling, en passant or the
counters, so the FEN's declared fields are recorded from the position's history and are not part
of the comparison.

| Fixture | Position | Angle | Expected FEN |
|---|---|---|---|
| `01-top-view` | starting position | overhead | `rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1` |
| `02-perfil-view-5-empty` | empty board | low | `8/8/8/8/8/8/8/8 w - - 0 1` |
| `03-perfil-view-6` | starting position | low, head-on | the starting FEN above |
| `04-perfil-view-8` | starting position | low | the starting FEN above |
| `05-perfil-view-9-e4` | after 1. e4 | low | `rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1` |
| `06-fianchetto` | after 1. e4 e5 2. Nf3 d6 3. Nc3 Nf6 4. g3 g6 5. Bg2 Bg7 6. b3 b6 7. Bb2 Bb7 8. d3 O-O 9. O-O d5 | low, pieces overlapping | `rn1q1rk1/pbp2pbp/1p3np1/3pp3/4P3/1PNP1NP1/PBP2PBP/R2Q1RK1 w - - 0 10` |

The positions come from the photographer's own descriptions (the top view and perfil-view-6
are the starting position; the fianchetto page lists every move) and were checked by eye
against the warped board. All six are read `WHITE_AT_BOTTOM`.

**Sourcing reality.** Wikimedia Commons was queried for CC0/public-domain chess photographs:
398 records, 22 downloaded at ≥700×500. The detector below found a board in only **6**. The
other 16 are cluttered, partly occluded, too oblique, or a close-up that cuts the board's
edge; their best checker contrast was 0.02–0.08 against 0.18–0.33 for the six accepted. The
six usable shots are one set by one photographer: three views of the starting position, one
of them after 1. e4, one empty board and one fianchetto position. That is the honest limit of
the sourced set, and it is the main reason the recommendation also asks for owner photographs
(see [Limitations](#limitations-and-what-to-do-next)).

## The harness and the seam

The measurement runs through the same contract the app uses (ADR-0005):

```
photo bytes -> Scan -> geometry -> 64 squares -> BoardRecogniser -> RecognitionResult.BoardRead
                                                              |
                                     chess-core Position/FEN <-+-> per-square accuracy
```

`run_spike.py` is the prototype recogniser: OpenCV geometry, then occupancy and piece
classification. It emits the seam's `BoardRead` field for field (`detected_quad` in photo
fractions, all 64 squares with a piece or null and a confidence, and the orientation). The
Kotlin `SpikeHarnessTest` replays those recorded readings through a `BoardRecogniser`, builds
the real `RecognitionResult.BoardRead`, and scores it with `chess-core`. The numbers in this
README and in `measurements.md` are the Kotlin harness's numbers, not a second calculator.

This split is deliberate: the candidate classifiers are Python/PyTorch/ONNX files, so the
measurement pipeline is Python. What ships behind the seam (#7) will be Kotlin/OpenCV/ONNX
Runtime; the seam contract, the fixture set and the scoring are the parts that carry over.

## Pinned grid geometry

The decision that comes out of the spike, to be implemented behind the seam:

1. **The board is the playing surface, not the frame.** A quadrilateral is proposed from
   adaptive-threshold and Canny contours; the proposals are scored by checkerboard contrast
   (8×8 cell means with alternating signs) times √area. The best few are refined.
2. **Refinement fits nine equally spaced grid lines** to the Sobel column/row profiles, then
   pins the grid phase by maximising the checker contrast over the two half-square phases and
   a small offset/spacing window. On the six committed fixtures the refined quad is the playing
   surface; when the frame dominates the strongest edges it can still slip (see
   [Limitations](#limitations-and-what-to-do-next)).
3. **The playing surface maps to a 1600×1600 canvas with a four-square margin**: the board is
   at pixels 400–1200, each square 100 px. Square `(row, col)` is at
   `(400 + 100·col, 400 + 100·row)`; row 0 is rank 8 for `WHITE_AT_BOTTOM`. The margin
   exists so crops that reach outside the board have pixels: chesscog's occupancy crop starts
   half a square before its square, and a far-rank piece rises above the board's far edge.
4. **Occupancy crop:** chesscog's published 2×2-square crop starting half a square before the
   square, resized to 100×100. This is the one occupancy stage used for *both* candidates.
5. **Piece crop is adaptive to the camera angle.** The crop is the square plus a small side
   margin, and an **above-margin** derived from the board quad's far/near edge ratio:
   `above = clamp(10 × (1 − far/near), 0.1, 1.0)` squares. Overhead (`far/near ≈ 1.0`) gives
   the square alone; a low angle (`far/near ≈ 0.88`) gives one square above, enough to
   capture the head of a far-rank piece that projects above the playing surface. The measured
   justification:

   | Fixture (far/near) | Square-only crop, pieces | Adaptive crop, pieces |
   |---|---|---|
   | `01-top-view` (0.998) | 25/32 | 25/32 |
   | `03-perfil-view-6` (0.885) | 8/32 | **25/32** |
   | `04-perfil-view-8` (0.883) | 8/32 | **26/32** |
   | `05-perfil-view-9-e4` (0.885) | 9/32 | **28/32** |
   | `06-fianchetto` (0.884) | 9/32 | **23/32** |

   The rule costs nothing on the overhead shot and recovers 14–19 pieces on each low-angle
   shot. The baseline is reproducible with `run_spike.py --crop square`; its full table is
   [`measurements-square-crop.md`](measurements-square-crop.md). This is why the crop is pinned
   to the board's perspective rather than to a fixed box.

6. **Classifier input:** zochess 224×224; chesscog's own published crop, 299×299. Both use
   PIL bilinear resize, `/255`, ImageNet mean/std, matching each project's pipeline.

Orientation is assumed `WHITE_AT_BOTTOM` from the photo; the app lets the owner flip it after
Confirm (ADR-0002/0009), so this is a proposal, not a gate.

## Measurements

The full table is in [`measurements.md`](measurements.md). The headline:

| Candidate | Squares | Pieces | Empty | Boards exactly right |
|---|---|---|---|---|
| zochess | **346/384 (90.1%)** | **127/160 (79.4%)** | 219/224 (97.8%) | 1/6 |
| chesscog | 257/384 (66.9%) | 38/160 (23.8%) | 219/224 (97.8%) | 1/6 |

Excluding the empty board (which is 64/64 and flatters both), zochess reads **282/320
(88.1%)** of the squares of real positions. Its best real board is `05-perfil-view-9-e4` at
60/64; the hardest is the fianchetto at 50/64, where pieces overlap and five empty squares
are read as occupied. **No real position is read exactly**, on either candidate. The empty
board is the only exact board.

The two candidates share the occupancy stage, so their empty-square columns are identical and
the difference is entirely the piece classifier: zochess names 79.4% of pieces, chesscog
23.8%. The residual zochess errors are concentrated in the kings and queens of this ornate
Staunton set (the king and queen are confused with bishops/knights), and in the overlapping
fianchetto position. That matches the zochess model card's own limitation note (pawn, bishop
and knight look alike from above).

**Chesscog's 23.8% is a model failure, not a harness artefact.** Its crop is a line-for-line
port of `chesscog/piece_classifier/create_dataset.py`: the same four-square margin, the same
per-rank above-margin, the same `col < 4` horizontal flip and bottom-left paste into the 2×4
square canvas, and the same ImageNet normalisation at 299×299. Running it on individual
squares gives the failure signature directly: the boxwood **white** pieces are labelled
`black-*` (white pawn a2 → black-bishop, white rook a1 → black-queen), while the rosewood
black pieces are often right (black rook a8 0.83, black queen d8 0.91). The synthetic-trained
classifier has learned a white-piece appearance that this set does not match. The three
starting-position photos therefore score the same 8/32, which is the expected signature of a
systematic colour failure, not a coordinate bug.

Latency, on the CPU that ran the spike (median of 3, batch inference, no GPU/NNAPI):

| Candidate | Median per-scan read | Median per-scan total | 32 piece crops |
|---|---|---|---|
| zochess | **1356 ms** | **3027 ms** | **1209 ms** (≈38 ms/crop) |
| chesscog | 1984 ms | 3656 ms | 1887 ms (≈59 ms/crop) |

`total` includes the Python detector (1.5–2.7 s per photo), which is a prototype and not the
cost of the eventual Kotlin/OpenCV implementation; the detector is most of the total. The
`read` column is occupancy (64 crops) plus piece classification (32 crops), which is the part
the classifier choice controls. zochess is ~1.5× faster per scan read and 4× smaller. The
model card quotes 52 ms/crop for DINOv2-S on an M1 TFLite, in the same range as the 38 ms/crop
measured here. Detection is a single timing run; warp and read are medians of 3.

## Licence verdict

ADR-0001 is the agreement: every weight file **and its training data** must be usable
commercially, free of charge, without publishing our source — the enumerated set is MIT,
Apache-2.0, BSD or public domain — and no non-commercial training data.

### zochess — `3v3r51nc3/zochess-piece-models`

* **Weight file we would ship:** `classifier/piece_classifier.onnx`, int8, 25 MB.
  The model card's table says **Classifier: MIT**; "Everything else is MIT". The Hugging Face
  repository's top-level licence is the bundle `mit-and-agpl-3.0`. The *detector* (`detector/`,
  YOLO11n) is the **AGPL-3.0** part — it is not used by this spike and must not ship.
* **Base model:** `facebook/dinov2-small`, **Apache-2.0**. Its pretraining corpus (LVD-142M)
  is unlabelled web data with no per-image licence; the base weights' published licence is
  Apache-2.0, but the corpus provenance is undocumented — the same kind of caveat as the
  author's own photos, and ADR-0001 asks for training-data provenance, not just a weight
  licence.
* **Training data:** the model card names ChessRender360 (CC BY 4.0), Roboflow "Chess Pieces"
  (Public Domain), Fenit (CC BY 4.0), Kaggle "Chess Piece Detection" (CC BY 4.0),
  Roboflow "chess-recognition" (CC BY 4.0), **plus the author's own photos and photos shared
  in online chats** with no per-image licence.

**Verdict:** the weight file itself passes (MIT). The training data contains no
non-commercial set, so ADR-0001's hard prohibition is satisfied. But four datasets are
**CC BY 4.0**, which is commercial and attribution-only, not public domain, and is *not in
ADR-0001's enumerated list*; and the author/online-chat photos are **undocumented**. This
needs the owner's ruling, not a silent "CC BY is close enough". If the owner accepts CC BY
4.0 as within the envelope, zochess passes with the five named datasets credited in the
Licence notice as CC BY 4.0 requires (dataset name, author, source link and the CC BY 4.0
link); the undocumented photos remain a caveat to record.

### chesscog — `georg-wolflein/chesscog`

* **Weight files:** `InceptionV3.pt` (piece) and `ResNet.pt` (occupancy), from the
  MIT-licensed repository's `0.1.0` release. MIT.
* **Training data:** the synthetic Blender renders, "Dataset of Rendered Chess Game State
  Images", OSF DOI `10.17605/OSF.IO/XF3KA`, **CC BY 4.0** — the training data of the shipped
  weights. The paper's real-photo evaluation set (ChessReD, CC BY-NC-SA) is not used to
  train these weights; that distinction is what keeps the hard NC prohibition satisfied.
* **Verdict:** weight files pass (MIT); the training data is fully documented and has no
  non-commercial set, but it is CC BY 4.0 — the same enumerated-list question as zochess,
  with none of the undocumented-photo caveat. ADR-0001's hard prohibition is satisfied; its
  enumerated list is not.

**Neither candidate uses ChessReD or any other non-commercial data.** The blocker for both
is the ADR's enumerated list versus CC BY 4.0, not the NC prohibition. The owner decides
whether CC BY 4.0 training data is acceptable; if it is not, neither candidate clears, and
the fallbacks are the owner's (buy a licence, relicense, or find a classifier trained only on
public-domain data) — the same escalation ADR-0001 describes.

## Recommendation

1. **Adopt the zochess DINOv2-S classifier** (`classifier/piece_classifier.onnx`, MIT),
   subject to the CC BY 4.0 ruling above and to accepting the 90.1% / 79.4% numbers. It beats
   chesscog decisively on every fixture, is ~1.5× faster per scan read (1356 vs 1984 ms), and
   is 4× smaller.
2. **Keep chesscog's MIT occupancy classifier as the occupancy stage.** zochess ships no
   permissively licensed occupancy model (its detector is AGPL), so the composition is
   OpenCV + chesscog occupancy + zochess piece classifier. It reads 97.8% of empty squares.
3. **Do not ship the zochess detector.** It is AGPL-3.0, derived from YOLO11; ADR-0001 rules
   it out. Geometry stays OpenCV (Apache-2.0).
4. **Pin the geometry above** — playing surface, 1600×1600 with a four-square margin, the
   adaptive above-margin driven by the far/near ratio — and implement it behind the seam in #7.
5. **Treat the result as a first proposal, not an unattended read.** 90.1% per square and
   1/6 exact boards means the Confirm editor (#8/#9) is doing real work; that was always the
   design, but the number makes the size of the job concrete. If the owner's bar is 94% per
   square, zochess misses it on this fixture set: that is an escalation with these numbers,
   not a reason to change ADR-0001.

## Limitations and what to do next

* **One set, one photographer.** Four of six fixtures are the same starting position from
  different angles; there are only three distinct positions (start, e4, fianchetto). The
  measurement is a real measurement of *this* wooden Staunton set at 1280 px, not a broad
  estimate. The Issue's note anticipated this: a small set of owner photographs (5–10 boards,
  different sets, angles and resolutions) is the next input.
* **No permissive piece detector.** zochess's detector is AGPL, so the spike crops the
  square (plus the adaptive margin) rather than a detected piece box. The zochess model card
  describes its pipeline as detector box × 1.25; our crop is a proxy. A permissive detector
  (or a Kotlin implementation of one) is the biggest accuracy lever left, especially for the
  overlapping fianchetto.
* **The geometry prototype is fragile and approximate on some shots.** The detector found only
  6 of 22 candidates, and the grid phase/line fit can slip by a square when the frame is
  included (a 2400 px re-encode of the e4 shot failed this way; the 1280 px Commons thumbnail
  works). On the six committed fixtures the grid lands close enough to read 78–94% of squares,
  but it is not exact: overlay the nominal 400–1200 grid and a few percent of the playing
  surface is outside it on the low-angle shots. Both candidates use the same grid, so the
  comparison is fair; an exact grid is #7 work.
* **Occupancy is the shared weak spot on dense positions.** It reads 100% of empty squares on
  five fixtures and 84.4% on the fianchetto; a better permissive occupancy model or the
  count-based correction zochess's own pipeline uses would help.
* **No count-based correction was implemented.** zochess's `example.py` adds chess piece-count
  rules (one king per side, ≤8 pawns, …) and reports 91.9% → 92.5% on its own scans; this
  spike measures the classifier alone, as the Issue asks. That is a cheap next step for #7.
* **Latency is CPU/Python.** It is a comparison between the two classifiers, not a phone
  benchmark. The production path (ONNX Runtime / NNAPI on Android) needs its own measurement.

## Reproducing the numbers

`predictions.json` is the recorded output of `run_spike.py`; the Kotlin harness recomputes the
accuracy from it. Two of these files are committed because the app ships them; the rest (166 MB) are
not, and `fetch_models.sh` downloads them once and verifies:

| File | SHA-256 |
|---|---|
| `zochess-piece-classifier.onnx` | `1db5971897dfc826bfbc6c0359068469605314d6a3d974fe5e324da909e74b2e` |
| `chesscog/piece/InceptionV3.pt` | `7f6ee7ae8d18423a325ed2862ab2db36a97d72e7b29dfe7f325fef9318b1b4ba` |
| `chesscog/occupancy/ResNet.pt` | `3bacbf8ac88b0bfd15e7b4806e8c0b2bc5de7f903fe133fdb34cd1d7094ad64b` |
