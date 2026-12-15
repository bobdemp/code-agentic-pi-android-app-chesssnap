# Corner finding is trained, with the classical detector as a fallback

Issue #43 asks for corner finding to become learned rather than tuned, and for that model never to make a
Scan worse than the detector it replaces. A durable automatic outline (ADR-0016) can tell that a grid is a
chessboard but cannot say *which* board in the photo it is: on `example_pics/ChessBoard1.jpeg` the fit
that includes the rail scores better than the playing surface's own fit, so the honest automatic answer is
Unreadable Board. Telling those two apart is what a model that knows what a board looks like is for.

## The decision

**A small corner model is trained from synthetic perspective warps of our own fixtures, exported to ONNX,
committed, pinned and consulted first.** No part of the seam changes: `BoardRecogniser` still takes a Scan
and returns one of the three results (ADR-0005, ADR-0007), and nothing above the seam knows a model
proposed the outline.

- **The data is ours.** `tools/corner-model/train.py` generates each training sample by taking one of the
  six spike fixture photographs, choosing a plausible board outline in a 128×128 frame, computing the
  homography that moves the fixture's known board corners onto that outline, and warping the photograph
  through it. Colour gain, blur, noise and JPEG compression are applied on top; about a sixth of the samples
  are crops of the photographs away from the board, labelled "no board". The photographs are the six
  Wikimedia Commons images by Wilfredo Rodríguez under CC0 1.0, so no attribution is required; their
  provenance is still recorded in the Licence notice. No third-party chess artwork is used, no owner
  fixture is trained on (`owner-board-01` is measurement-only, ADR-0018), and no Ultralytics or YOLO code or
  weights are involved: training and ONNX export are PyTorch/torchvision, and OpenCV/Pillow/numpy only
  generate the synthetic warps and read the photographs, as ADR-0015 permits.
- **A confident proposal, not a read.** The network regresses four corners as fractions of the photo and a
  confidence. Its corners are fed to `BoardGeometry.refineOutline`, which runs the same grid search and the
  same checkerboard check the classical path runs. A grid that alternates light and dark is believed even
  when its line tiling is below the floor an *automatic* proposal needs: the line tiling is the evidence
  that an unseeded fit stopped inside the board, and a model that says where the board is supplies that
  evidence instead. This is what makes the owner's pale board readable from a correct outline even though
  its tiling measures 1.21 against a 1.35 floor (ADR-0016). A grid that does not alternate is not read.
- **The fallback is the classical detector.** The model is consulted first. If it is unsure, cannot load,
  or its outline does not refine to a checkerboard, `BoardGeometry.findBoard` runs exactly as it did
  before. If that also cannot establish a trusted grid, the result is Unreadable Board, which offers
  Adjust. A photograph with no board at all stays No Board Found; that is the distinction the app already
  tells its owner apart.
- **On every fixture measured, the model can cost time, never accuracy.** The report reads both ways — the
  model-first Recogniser and the same Recogniser with the model stood down — and asserts the automatic
  read is at least the classical one. The report also records the model's own latency per board and its
  confidence. The model is 2.3 MB and a scan's corner inference measured about 9–23 ms on the JVM in this
  run, against a one-to-two-second scan, so the cost is a rounding error beside the classifiers.

## What the measurements say

The model's corners on the six un-warped fixtures are within **0.003–0.006 of the photo** of the corners
the spike recorded: a seed well inside an eighth of a square, which is the scale the grid refinement needs.
On its synthetic training distribution its mean corner error is about 0.008 at the median and 0.013 at the
ninetieth percentile. Its confidence on a board is about **0.51**; on a photograph with no board it is
about **0.00003**, and the floor is **0.45** between them with a wide margin either side. On the owner's
photograph it is **0.03**, because that board is measurement-only and never entered training.

The model-first report reads slightly *more* of five of the six spike photographs than the classical
detector does (one to two squares each), the same on the sixth and on the drawn Digital boards, and
Unreadable in the same place on the owner's board. Every per-fixture floor is its own new row less a
square. Corner finding is reported in its own section for every fixture, including the paths that did not
read: `Classical`, `Automatic`, `Never worse`, corner confidence and latency.

## What this does not fix

- **The owner's photograph is still Unreadable automatically.** Its provenance is measurement-only, so
  the model may not be trained on it (ADR-0018); without it the model is unsure there and falls back to
  the classical fit that ADR-0016 already refuses. Adjust still reads it. If the owner supplies boards
  under written permission for training, the same tool can train on them, and this is the first place the
  new rows would show it.
- **Six photographs are not a general board detector.** The model was trained to place boards that look
  like these six, which is what the acceptance bar asks for and no more. It is not trained on lichess
  screenshots or on the owner's piece set, so a screenshot's confidence is low (0.02–0.03 here) and the
  classical path reads it; the Digital board's pieces remain the separate follow-up ADR-0017 records.
- **The model's confidence is calibrated on synthetic warps, not on a wide photographic distribution.**
  The grid check is the outer guard, and the report's model-against-classical rows are the measurement
  that would catch a regression. A larger, independently photographed training set is the way to make the
  confidence mean more than it does today.

## The tests

- `CornerModelTest`: the model places every fixture's four corners within an eighth of a square and is sure
  of a board; a photograph with no board in it is not one it is sure about.
- `BoardGeometryTest`: an outline a corner model proposes is refined to the same board the classical
  search finds; an outline on a smeared board is not one the app believes.
- `RealBoardRecogniserTest`: a sure model is consulted before the classical search and reads a photo the
  classical search alone refuses; an unsure model falls back to the classical read; a sure model and the
  classical search both failing is Unreadable Board. The accuracy report's `## Corner finding` section is
  written, its latency is recorded, and every fixture asserts the automatic read is never worse than the
  classical one.
- `LicenceNoticeTest`: the committed notice records the corner model, its SHA-256 pin, its training tool,
  its CC0 fixture photographs and the absence of third-party chess artwork.
