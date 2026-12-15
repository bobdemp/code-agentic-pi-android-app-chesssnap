# A Digital board is read by the Recogniser's own path, cell by cell

Issue #41 asks for a screenshot of a lichess board to be read **exactly, in one action, with no corner
placement**. A Digital board is flat, upright and exactly eight by eight: there is no perspective to
correct and no piece leaning over its square. The physical path does both anyway — it warps the playing
surface onto a canvas, and crops a piece with an above-margin that grows as the camera tilts — so the
Recogniser gains a **second path**, and the seam, the screens, the editor, the Position and the
exporters do not change at all.

## The decision

**The seam does not change; the Recogniser chooses the path.** One Scan in, one Recognition result out,
the outline overload as before (ADR-0005), the same three outcomes and no provenance field (ADR-0007).
`RealBoardRecogniser.readBoard` picks the crops from the board's own outline: a Scan can carry no kind,
and a Board Read cannot say how it was read, so the picture has to be enough. Both paths return a Board
Read of the same shape, and Confirm, Adjust, the editor, the Position and the exporters never branch on
which one ran.

**The outline says which board is one.** A photographed board shows its playing surface as a trapezoid;
a board drawn by an app — or photographed from directly above it — shows a rectangle square with the
picture. `PixelQuad.isFlatAndUpright()` asks exactly that, within **2%** of the board's own width and
height. The floor is measured, like the geometry's others: the drawn Digital board and the overhead
fixture measure 0.3–0.4%, because the grid refinement lands within a couple of pixels of the squares, and
the five fixtures photographed at a low angle measure 6.1–6.6%. The floor sits between the two with more
than a factor of three either side, so neither a refinement's two pixels nor a camera held slightly
askew crosses it. The check cannot tell a screenshot from a board the camera looked straight down on,
and it does not try: neither has perspective to correct or overlap to handle, so both are read the same
way.

**A Digital board's 64 cells are cut from the picture itself.** `DigitalBoardCells` divides the board's
own rectangle into its eight cells each way — boundaries rounded to whole pixels, so neighbouring cells
share an edge — and hands the two classifiers the same crops they get on the physical path, from the
picture rather than from a canvas:

- the occupancy classifier still reads the two-square crop it was published with, because that crop is
  the classifier's input rather than the physical path's perspective — cut from the picture's own cells,
  and held on the picture where the picture ends (a screenshot whose board fills the frame has no margin
  to give it, and nothing is painted in);
- the piece classifier reads **the exact cell**: the board is flat, so the piece is inside it, and there
  is nothing above to reach for and no neighbour's pixels to take in.

So neither the warp (`getPerspectiveTransform` and `warpPerspective`) nor the above-margin
(`BoardGeometry.aboveMargin`) runs on a Digital board, and nothing is resampled. The rest is unchanged:
the same two committed classifiers, the same `Confidence` rule, the same proposed Orientation, the same
Board Read.

**Everything above the seam stays as it was.** Reading a screenshot is the gallery button, one pick, and
the Confirm screen a photograph already reaches; Use board hands the same board to the same editor, and
Export writes the same FEN and PGN. Nothing in `ui/`, `editor/`, `export/` or `:chess-core` was touched.

## What the report measures

The accuracy report scores photographs and Digital boards in one table with one set of columns (#39), so
the two paths are comparable row for row. Two drawn Digital boards are scored, each from the app's own
artwork (ADR-0014):

- **The empty one: 64/64 squares exact, `Exactly right: yes`.** That is the Issue's first acceptance
  criterion: a flat, upright board image read with all 64 squares exact, no Adjust, and the Position it
  exports is `8/8/8/8/8/8/8/8 w - - 0 1`.
- **The starting position on the same board: 34/64 squares, 2/32 pieces, 32/32 empty squares.** The two
  existing classifiers do not name drawn two-dimensional pieces: the occupancy stage finds 2 of the 32
  and reports the other 30 as confidently empty, and the piece classifier agrees with it on those 2.
- **`01-top-view.jpg` now takes the exact-cell path**, because the camera saw that board square-on. Its
  row moved from 59/27 to 57/25 when the crops lost the warped canvas's padding (its empty squares are
  32/32 either way, so the board is found in the same place), and its floor moved with the row as
  ADR-0016 set the convention. The other five photographs are read exactly as before.

Each fixture's floor is its own row less a square, the Digital boards' included: the empty board keeps a
perfect floor, and the starting position's is as low as its row is, because a floor is there to catch
the path reading less than it does today and not to bless the number.

## The follow-up this records

**The owner's lichess screenshots are not in the repository yet** — #42 waits on them — so the piece
mismaning the Issue anticipated is measured on the board we can draw today. It is there: on a drawn
board the existing piece classifier and occupancy stage report the pieces as empty, so an exact read of
a screenshot *with pieces on it* is what this work does not yet deliver, and the empty board is the one
whose exact read is asserted.

That is the recorded follow-up ticket, as #36 named it: **a small 13-class classifier trained on crops of
the owner's own lichess screenshots**, its own ticket and not part of this one. When the owner's
screenshots join the fixture set (#42), they are more rows of the same kind in the same report, and that
is where the measurement that decides it lives.

## What this does not fix

On the emulator, `03-perfil-view-6.jpg` reads 56 squares against a device floor of 57 that #38 set and
#40's geometry change did not update. It fails there before this work and after it, and the fixture's read
is not otherwise touched by it: the row and its floor are #40's to reconcile.

## What the owner sees

A screenshot picked from the gallery lands on Confirm with its 64 squares, its outline and its ghosts,
exactly as a photograph does, and Use board opens the editor on it with no Adjust in between. The
exported FEN is byte for byte the Position the board holds, so it can be pasted into another tool.

## The tests

- `DigitalBoardTest`: an outline square with the picture is flat and upright and a photographed one is
  not; the fixture photographs take the physical path wherever the camera stood at an angle; a Digital
  board's piece crop is that cell's own pixels with nothing above it, its occupancy crop is the
  two-square crop of the picture's own cells, and a crop that leaves the picture holds what there is.
- `RealBoardRecogniserTest`: a flat, upright board is read exactly in one pass, and what the editor and
  the exporters make of that read is the Position it holds — the FEN, checked against the expected one;
  the report scores both drawn Digital boards by the photographs' columns; every floor follows its row.
- `ScreenshotPathTest`, on the emulator: a drawn screenshot goes in through the gallery seam to the app's
  armed Recogniser, one tap, and reaches Confirm, the editor and Export — no screen branches on the path,
  and nothing above the seam changed.
