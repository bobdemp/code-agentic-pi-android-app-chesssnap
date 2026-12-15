# An outline is trusted, or the board is unreadable

Issue #40 asks for a **durable outline**: the grid the Recogniser puts on a board has to be the board's own
squares — not the rail around them, not the photo's frame — and where it cannot be, the app must say so
rather than hand the editor a grid it does not believe. The three outcomes of ADR-0007 are enough for that,
so **no fourth outcome and no confidence field is added to the seam**: a fit the app cannot trust is
**Unreadable Board**, the outcome that already routes its owner to Adjust (ADR-0013).

## What was wrong

A grid was fitted by nine equally spaced lines on the Sobel profiles, and then pinned to the strongest
checker over **the two half-square phases and a ±6 px offset with ±3 px of spacing** around that fit. Two
things follow from a window that narrow.

- **A one-square shift is invisible to a checkerboard.** Both phases score the same, so only the search
  could tell them apart, and only within a window. A line fit that locked onto the pieces' bases, or onto a
  rail a square wide, was then pinned to the nearest grid that still checked — a rank in.
- **A tenth of the spacing is outside the window.** An outline proposed on the rail around the squares is
  one to three squares bigger than the board all round, which makes its cells 10–30% narrower on the
  refine canvas. The ±3 px window could not reach the board's own spacing from there, so the fit stayed on
  the proposal rather than on the squares.

The consequence on `example_pics/ChessBoard1.jpeg`: the app read 64 squares of a grid inset from the
playing surface, with both back ranks and both kings missing, and Confirm presented it as a confident read.
The app could not tell that read from a good one, which is what the Issue is about.

## The decision

**The search is the board's, and the trust is measured.**

- **The grid is searched, not pinned.** Both half-square phases, a whole half-cell either way (in eighths
  of a cell), and a tenth either way of the fitted spacing are searched coarsely; the winner is narrowed at
  a sixteenth of a cell and a fiftieth, and placed to a pixel at the end. The photo is then read again
  around the result, with two cells of the photo's *own pixels* around it rather than black, so a grid
  that wants to continue outwards has pixels to continue into.
- **A grid that stopped inside the board is continued outwards.** The ring of eight cells just outside a
  grid continues the pattern exactly when the grid was a cell short, so each side moves out a cell while
  six of the eight agree with the colour the pattern says they should be, and while the moved grid is no
  worse a checkerboard than the one before it. Two cells a side is the limit: a rail is about a square
  wide, and beyond that it is not the board's own squares.
- **What comes back is the grid's quad, never the proposal's.** That is what makes a proposal bigger than
  the board harmless: the frame of a photograph earns its place in the ranking on area, refines to the grid
  inside it, and so reports the board. Ranking proposals by area stays, because it only decides where the
  search starts.
- **A fit is believed only on two measures.** Its 64 cells must alternate light and dark
  (`MIN_CHECKER_CONTRAST`, unchanged: that there is a chessboard here at all), **and** its own nine lines
  each way must account for the edge energy of the region they run through — the share of the energy on the
  lines over the share of the area the lines cover, `1.0` being energy spread evenly and a grid therefore
  that could be anywhere. The second measure is the new one, and it is what a checkerboard cannot say: a
  grid half a square out alternates as strongly as one on the squares, and only its lines know.
- **The floor between the two is measured, not chosen.** The six fixture photographs are boards the
  pipeline fits, and their grids measure **1.52 to 2.82**; the example photo, whose outline is the one the
  Issue is about, measures **1.18**. The floor is **1.35**, below every board the pipeline reads and above
  the fit it must not pass on, with about a tenth of the measure to spare either side.

## What the owner sees

`example_pics/ChessBoard1.jpeg` is now **Unreadable Board**, so its owner is offered Retake and Adjust
where it used to get a grid that looked right and read every square wrongly. Reading it again inside the
playing surface's four corners is a Board Read of that outline which names **18 of its 26 pieces** — the
same number ADR-0013 measured, and the floor in `ExamplePhotoTest` stays below it at 16.

Because the outline is what a read stands on, the grid Confirm draws follows the read's own squares: the
board is divided through the **perspective** the photo shows (Heckbert's square-to-quad projectivity), not
by interpolating along the outline's four edges. On a board photographed at an angle those are not the same
lines — half way along the photo is not half way along the board — and the interpolation drew a grid that
implied a shift the read did not have. The ghosts Confirm places are cells of that same grid.

## What this does not fix

**The automatic read does not land on the playing surface of the example photo.** The measures above cannot
pick it out there: the rail is wooden, the board's pieces are dark and dense on both back ranks, and the
fit that includes the rail scores *better* on both measures (0.221 contrast and 1.34 tiling) than the
playing surface's own (0.221 and 1.21). Telling those apart is corner finding that knows what a board looks
like, which is #43's trained model with the classical detector as its fallback. Until then the honest
answer for that photo is the one this ADR gives: the app does not know where the board is, says so, and
offers the owner the two ways it can be fixed — Adjust now, and a better automatic outline later.

The accuracy report is regenerated by the same test run and moves no aggregate: 349 of 384 squares over the
six photographs and 219 of 224 empty squares, the same as before this work, with `01-top-view.jpg` up a
square and `06-fianchetto.jpg` down one. The outline got durable, not the classifier.

## The tests

- `BoardGeometryTest`: the fixtures are still found where the spike's recorded run found them; a **drawn**
  board with a rail and a table around it is found on its squares rather than on either; the example photo
  is `GridNotEstablished` on the *tiling* measure while its contrast clears the checker floor, which is the
  distinction this ADR turns on.
- `ExamplePhotoTest`: the automatic read of the example photo is Unreadable Board, and the same Scan read
  inside the playing surface's corners is a Board Read of that outline naming at least 16 of its 26 pieces.
- `BoardGridTest`: a board photographed at an angle is divided through its perspective, at the points a
  hand-written homography says, and a board seen square-on is still divided in equal steps.
- `RealBoardRecogniserTest`: every fixture still reads to a Board Read, the report is regenerated, and each
  fixture's floor is now its own row less a square, so the floors state what this pipeline reads rather than
  what the spike once did.

## Amendment (2026-12-15): corner finding is trained now

[ADR-0019](./0019-corner-finding-is-trained-with-a-classical-fallback.md) adds the trained corner model
this Decision named as #43's work. The model is consulted first, and a *confident* seed is read on the
checkerboard measure alone even when its line tiling is below the 1.35 floor — so an outline on the
owner's playing surface can be read from the model where the automatic fit was refused. The owner's
photograph itself stays Unreadable Board automatically: its provenance is measurement-only, so the model
may not be trained on it, and it is unsure there. The model reads five of the six spike fixtures one to
two squares better than the classical detector and the same on the sixth; on every fixture the report's
corner section asserts it is never worse.
