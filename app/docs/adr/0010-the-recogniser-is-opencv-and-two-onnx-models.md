# The Recogniser is OpenCV geometry and two ONNX classifiers, and its weights are a build input

`BoardRecogniser` (ADR-0005) now has its real implementation: `RealBoardRecogniser` decodes the Scan,
finds the playing surface and its eight-by-eight grid with OpenCV, warps the board, and reads each square
with two ONNX classifiers. It is the only app code that touches pixels, OpenCV, ONNX Runtime or a weight
file. Everything above the seam still sees a `RecognitionResult` and nothing else, so Confirm, the editor,
the Position and the exporters were not touched to accommodate it.

The pipeline is the one the spike pinned and measured (#6, `tools/recogniser-spike`), ported rather than
reinvented. Its arithmetic is unchanged: the same downscale to 1100 px, the same contour proposals, the
same nine-line grid fit and phase search, the same 1600 px canvas with a four-square margin, the same
occupancy crop and the same far/near-driven piece crop, and PIL's bilinear resize for the classifier
input rather than a lookalike. **The adopted pair** is zochess's MIT DINOv2-small piece classifier (25 MB
int8 ONNX) and chesscog's MIT occupancy classifier, exported from its published PyTorch checkpoint to
ONNX because nothing on a phone can load the checkpoint. Together they read the six fixture boards at
**349/384 squares (90.9%)** and **130/160 pieces (81.3%)** on the JVM and **348/384 and 129/160** on the
emulator, against the spike's measured 90.1% and 79.4% — no fixture reads worse than the pipeline that
was measured.

Weights are a **build input, not a committed file**. ADR-0001's enumerated licences are MIT, Apache-2.0,
BSD and public domain; both adopted models are trained partly on CC BY 4.0 data, which is
attribution-only rather than public domain, and the spike left that question open for the owner. Committing
the weights would answer it silently. So: `syncRecogniserModels` copies the pinned files into the APK when
the checkout has them (`tools/recogniser-spike/models/`, or `-Pchesssnap.models.dir=`), the provision is
recorded in the Licence notice with the datasets' attribution and the open question, and
`assembleRelease` refuses to build without them — a release must not ship a stand-in board, nor a file
nobody pinned. A build without them answers Scans with the fake, as the committed state of this
repository does. **The licence ruling itself is a precondition no build can check**: it is recorded in
the notice, and it has to be answered by the owner before anyone arms a release with these files.

## Consequences

- Swapping the classifier, its runtime or the model file touches `RealBoardRecogniser` and its two
  classifier wrappers, `RecogniserWeights`, `model-pins.tsv` and the Licence notice — and nothing above
  the seam.
- The recogniser's tests run the real pipeline on the JVM against the desktop builds of the same two
  natives the app ships, so a geometry or preprocessing change is measured in seconds; the instrumented
  test replays them on a virtualised phone, which is where the Android natives are proven. Both are
  reported, and both are skipped when a checkout has no weights.
- **Latency is the open performance question, and the emulator does not meet the spike's accepted
  budget.** A scan takes a median of 3.1 s on this machine's CPU, against the spike's 3027 ms — the same
  order, on comparable hardware. On the virtualised phone it takes a median of 10.2 s: an x86_64 emulator
  gives the int8 graphs no vector acceleration, and the occupancy export measures 4× faster as fp32 than
  as int8 there. Which of those numbers a real ARM phone lands on is not something this Issue could
  measure, and it is the follow-up that matters most: a phone benchmark first, then XNNPACK, static
  quantisation or an fp32 occupancy stage if it is needed.
- ONNX Runtime's Android artefact declares `INTERNET` and `ACCESS_NETWORK_STATE` and registers a
  telemetry initialiser of its own. Both permissions and the provider are removed in the app's manifest
  (`tools:node="remove"`), which keeps ADR-0003's promise that nothing leaves the phone and that the app
  ships no analytics; `OfflineOnlyTest` fails on the device if either comes back.
- The app gains ~36 MB of weights and ~130 MB of native libraries across four ABIs. An ABI split and a
  smaller occupancy stage belong with the release build (ADR-0006), not here.
- **OpenCV is pinned to 4.9.0 because its desktop build is published at that release**, which is what
  lets the JVM suite run the same geometry as the app in seconds; the app and its tests are on one
  version instead of two. The cost is lint's `Aligned16KB`: 4.9.0's `libc++_shared.so` is not 16 KB page
  aligned, which Play requires for arm64 on Android 15 and later. A release must move the AAR (and find a
  desktop equivalent, or run the pipeline tests only on a device) before it ships.
- Two outcomes, two thresholds: a photo with no board-shaped quadrilateral is No Board Found, and one
  whose board-shaped outline yields no grid that checks above the floor is Unreadable Board. The spike's
  data puts non-board photographs at a checker contrast of 0.02–0.08 and boards at 0.18–0.33, so
  "readable board" is a clean distinction; "a board is there but unreadable" and "a large object that is
  not a board" are not distinguishable by contrast alone, and a photograph of a big non-board object
  therefore reads as unreadable rather than as no board. Both send the owner to the same next step.

## Amendment (2026-12-14): the weights are committed files, and a build without them says so

ADR-0015 answered the licence question this Decision left open — CC BY 4.0 training data is inside
ADR-0001's envelope with attribution — so "weights are a build input, not a committed file" no longer
has a reason. **Both weight files are committed** at `tools/recogniser-spike/models/`, where
`syncRecogniserModels` finds them without anyone fetching anything, and the Licence notice records each
file's provenance and the CC BY 4.0 attribution its training data requires.

What stays as it was: the SHA-256 pins in `model-pins.tsv` and the refusal of a file that does not match
them, the copy into `assets/models/`, `-Pchesssnap.models.dir=` as the way to point a build elsewhere,
and `assembleRelease`'s refusal to build without them. What is added is the proof, and the words:

- `requireArmedDebugApk` reads the packaged debug APK and fails the build if either pinned file is not at
  `assets/models/` in it. The debug APK is the one CI hands out, so "the APK clients install is armed"
  is now a fact the build checks rather than one a human confirms.
- A build that somehow carries no weights is no longer silent. It still answers Scans with
  `FakeBoardRecogniser`'s scripted board, and Confirm says on screen that the board is a stand-in rather
  than a read, so a mis-provisioned build cannot be mistaken for a recogniser that reads nothing. The
  seam is untouched: `standInBoard` is a fact about the build, passed down to the screen, and there is no
  fourth Recognition result and no provenance field on a Board Read (ADR-0007).
- The real-pipeline tests no longer stand down when a checkout has no weights: they fail, because a
  checkout without them is broken rather than merely unarmed. CI's pull-request lane runs the app's JVM
  tests, so the accuracy report is written on every run instead of only on a machine that fetched models.

## Amendment (2026-12-15): a third model places the board

[ADR-0019](./0019-corner-finding-is-trained-with-a-classical-fallback.md) adds a third committed ONNX
file, `corner-model.onnx`, our own trained four-corner model. It is consulted first and the classical
geometry in this Decision remains the fallback, so the pipeline above the geometry is otherwise unchanged:
the same two classifiers read the 64 squares, the same Board Read comes out, and the pins, the asset sync
and the licence record cover all three files.
