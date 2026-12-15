# A Recognition result is one of three outcomes, and every square carries a Confidence

`BoardRecogniser` answers a `Scan` with a `RecognitionResult` (ADR-0005), and there are exactly three of them: **No Board Found**, **Unreadable Board**, and a **Board Read**.

Three outcomes, not a nullable board and not a boolean, because the two failures send the owner to different actions: no board means stop looking for one in this photo, an unreadable board means the board is there and needs a retake from another angle. The app has to say those two things in different words, so the difference belongs in the type rather than in a message each screen invents for itself.

A Board Read holds **all 64 squares** — a `ReadSquare` is a piece-or-empty plus a `Confidence` in `0..1` — and refuses to be built without them. A read that is missing squares is not a board, and letting an incomplete board travel would push a 64-square assumption into every screen in the app. A `Confidence` never gates anything on its own: it is advisory data, so the editor can point at the squares most likely to be wrong without the seam having to decide a threshold.

The result also carries the board's **quad** and the **Orientation** it was read in. The quad is four corners as fractions of the photo's width and height, so a result does not depend on the size the photo happened to be decoded at. Orientation names where White's first rank sits in the picture; a photograph cannot settle it (ADR-0002), so it is proposed and always changeable.

The **fake** ships in main sources, not test sources, and scripts a Board Read of the initial position by default. Until the real recogniser lands (#7) the app itself runs on it, which is what lets the gallery route and Confirm be built and used before a model exists. The Scan carries the image bytes in memory and nothing else; no photo is written to storage or uploaded (ADR-0003).

## Consequences

- Every screen and the editor can be built and tested against the fake, and swapping detector, classifier or runtime touches one implementation.
- A gallery photo currently reads as the initial position. That is a stand-in for the real recogniser, not a claim about the photo.
- Anything that draws the photo itself needs the Scan, so the Scan→Confirm path keeps the Scan beside the result: `ScanState.Read(scan, result)`.
- A read of a board seen from the Black side is expressed as `Orientation.WHITE_AT_TOP` with the squares already resolved to algebraic names; the screen shows it the way it was read, and choosing the other reading (#5) changes what "Use board" hands on.
