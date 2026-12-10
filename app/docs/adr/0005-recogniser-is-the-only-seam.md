# The Recogniser is the only seam between the app and the model

Everything that knows about pixels, OpenCV geometry or TFLite sits behind one interface: a Scan goes in, a Recognition result comes out — No Board Found, Unreadable Board, or a Board Read with 64 squares, their Confidences and an Orientation. The editor, the Position, the exporters and every screen sit above it and know nothing else about how a board was read.

This is deliberate: it is the one boundary where the implementation is most likely to change (a different classifier, a different detector, a different runtime), and the one place where a real dependency would make tests slow and flaky. One seam, at the highest point, means the whole UI and editor are tested against a fake recogniser, and the real one is tested in exactly one place: Fixture boards.

## Consequences

- The model and OpenCV types never appear above the seam, so swapping classifier or runtime touches one implementation.
- Accuracy is measured at the seam against Fixture boards, which is also where a future upgrade is judged.
- Because the fake is trivial, the editor can be built and tested before any model is chosen.
