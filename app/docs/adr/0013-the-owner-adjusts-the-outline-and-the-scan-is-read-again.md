# The owner can adjust the board's outline, and the Scan is read again inside it

The Recogniser places the board itself, and on some photographs it places it wrongly. `example_pics/ChessBoard1.jpeg`
is one: the board's white surround merges with the table, no contour proposes the playing surface, the
whole-photo frame wins the checker score and the grid fit compresses by about a rank. The recognition
is a Board Read with 64 squares, every one of them in the wrong place, so Confirm says nothing is
wrong and the editor would need all 64 squares corrected. Retaking is the only way back, and the photo
is not the problem.

So the owner can now **adjust the Outline**: Confirm shows the board's four corners over the photo, the
owner moves them onto the board, and **Read board** reads the same Scan again inside them.

**The outline is the only part of a read the owner sets before it happens.** Moving it is not a
Correction (ADR-0011): a Correction changes a Board after a Scan has been read, and it cannot rescue a
read whose board is in the wrong place, because every square is wrong at once. Adjusting is also not a
new Scan: the photo, and the in-memory bytes the owner chose, are the same; only the four corners are
theirs.

**The seam grows a second way in, not a second seam.** `BoardRecogniser.recognise(scan)` still means
"look for a board in this photo"; `recognise(scan, outline)` means "warp these four corners and read the
squares inside them". The real recogniser skips its geometry stage and reads the outline it was given;
everything after that — the warp, the two classifiers, the Confidence of a square, the Orientation
proposal — is unchanged (ADR-0010). The fake answers the outline too, so every screen test drives the
whole path without a model. An outline whose corners cross, stand on top of each other or lie flat has
no board inside it, and is answered as Unreadable Board rather than warped into a folded read.

**Adjust is offered from every Confirm body.** A Board Read starts from the outline it reported; No
Board Found and Unreadable Board start from the photo inset a tenth, so a photo the Recogniser could not
read at all has a way forward that is not "retake". Cancel returns to the read that was there. The
starting outline is always a proposal the owner can throw away.

**The screen is the photo and four handles.** Each handle is a 48 dp drag target with four
accessibility actions — left, right, up and down, a hundredth of the photo each — so an outline can be
adjusted by a screen-reader user as well as by a drag. A corner is held on the photo, so no drag can
put the outline outside the picture the Recogniser decodes. The photo and the outline share the same
fitted rectangle as Confirm's overlay, so the corners the owner sees are the fractions the recogniser
warps.

## Consequences

- A photo whose board the recogniser misplaces or never finds is now recoverable without retaking it,
  which is what the Issue's example asked for. The automatic detection is not changed: making the
  contour hunt find a board whose surround is the colour of the table is a separate, riskier question,
  and a wrong automatic read is exactly what Adjust is for.
- The seam's contract is two reads of one Scan, so `ScanState.Reading` carries the outline it is reading
  inside, and a read that a later one overtook is identified by the outline as well as the Scan.
- The fake carries a second scripted result, `scriptedInsideOutline`, so a screen test can show a
  failure becoming a board without a recogniser that models anything.
- The Outline is geometry, never pixels: the photo is decoded to draw it and never re-encoded, so
  ADR-0003's promise that nothing is written or uploaded is untouched.
- The tests are the ones the decisions name: `BoardQuadTest` for the corners and what makes an outline
  unusable, `ScanFlowTest` and `FakeBoardRecogniserTest` for the second way in (including two
  adjustments of one Scan, where the later wins), `BoardGeometryTest` for the outline's pixels and its
  tilt, `RealBoardRecogniserTest` for the real warp honouring the outline it is given (and refusing a
  crossed one without a model), and the screen tests for the handles, the read, cancel and a photo that
  cannot be shown.
- **`ExamplePhotoTest` is the Issue's own acceptance.** It reads `example_pics/ChessBoard1.jpeg` through
  the real pipeline inside the playing surface's four corners, asserts that outline is not the one the
  automatic geometry found, and requires at least 16 of the photo's 26 pieces to be named. The measured
  read is 18; the automatic read, which lands on the photo frame, names 14. *(Amended 2026-12-14: "it
  stands down when the checkout has no weights, so CI without them would not catch a broken adjusted
  read" no longer holds — the weights are committed, so the test runs and fails rather than standing
  down, and CI's pull-request lane runs it. See ADR-0010's amendment.)*

## Amendment 2026-12-15: Adjust is offered *because* the automatic read is doubted

This ADR's first consequence — "making the contour hunt find a board whose surround is the colour of the
table is a separate, riskier question, and a wrong automatic read is exactly what Adjust is for" — turned
out to want the second half of the sentence, not the first. On `example_pics/ChessBoard1.jpeg` the
automatic outline is inset from the playing surface by most of a rank, and this ADR's acceptance recorded it
as a **Board Read** that names 14 of the photo's 26 pieces; the editor was then handed 64 squares on a grid
the recogniser had no business believing.

[ADR-0016](./0016-the-outline-is-trusted-or-the-board-is-unreadable.md) is where that changed: a fit whose
grid the app cannot trust is **Unreadable Board**, the third outcome, so this photo now arrives as the doubt
it always was and Adjust — which this ADR built — is what reads it. The rest of this ADR stands unchanged,
including the outline being the only part of a read the owner sets before it happens, and
`ExamplePhotoTest`'s floor of 16 of 26 pieces, which the adjusted read still meets at 18.

So the paragraph above is amended twice over: `ExamplePhotoTest` no longer asserts that the automatic
outline is "not the one the playing surface has" as a Board Read — there is no automatic Board Read to
compare against any more — and the automatic read names nothing rather than 14 pieces.
