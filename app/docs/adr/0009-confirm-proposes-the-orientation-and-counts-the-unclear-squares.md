# Confirm proposes the orientation itself, turns a board half a turn, and never hides an unclear square

A photograph cannot say which way round the board is (ADR-0002), so the Recogniser proposes an Orientation and Confirm proposes one again for its owner: **White at the bottom of the picture**, unless that reading would put a pawn on a back rank — impossible in a real game, so the photo is almost certainly from the other side — in which case Confirm silently turns it the other way round. The rule is the FEN legality rule, reused from `IllegalPositionWarnings.backRankPawns` rather than restated. Turning a board keeps its physical reading and renames its squares: the piece the photo's bottom-left corner held is still there, and only the algebraic name changes. That is why **Use board hands on the board as it is shown**, not the read exactly as it arrived.

`Orientation` has exactly two values (ADR-0002, ADR-0007), and for a board seen from above "rotate it half a turn" and "look at it from the other side" are the same correction, so **Rotate and Flip both turn the board half a turn**. They are two affordances because the wireframes offer both and owners reach for different words; the domain word stays Orientation.

A **Confidence below half** is what the app calls an unclear square. It never gates anything (ADR-0007): Confirm counts the unclear squares in words, and the editor (#8) will step through exactly those. An owner who reads the screen rather than looks at it hears the orientation, the count and every control.

The photo is drawn with the detected quad outlined and the 8×8 grid laid over it in the board's perspective, so the owner can tell whether the right rectangle was found before trusting it. If the photo cannot be decoded, Confirm falls back to the board that was read rather than showing a blank space, and says so.

## Consequences

- The proposal is a guess that is not announced when it wins: a silent flip only ever corrects an impossible reading, and Rotate and Flip overrule either way.
- The grid geometry and the proposal are pure functions with JVM tests; the screen only scales them into the photo it drew.
- The editor (#8) receives the turned board, so the Orientation and the squares it shows agree from the first frame.

## Amendment (2026-12-14): the read is drawn over the photo, one ghost piece per square

Issue #37 made the screen answer the question it asks. A Board Read now draws **one ghost piece per
square** over the photo: the piece the read put there, at half opacity so the photo's own piece stays
visible underneath, because comparing the two is what "Looks right?" is for. A ghost is placed from
the read's own **Outline and Orientation** through the same fitted rectangle the grid and the outline
are drawn through, so Rotate and Flip turn the pieces with the board instead of leaving them behind,
and a board photographed at an angle puts its ghosts in the cells it was read in. A ghost is no wider
than its cell's narrowest side, so it reads as that square's own rather than its neighbour's.

An **unclear square carries the editor's own marker** — the dark badge with the light red question
mark (ADR-0011) — and the marks on the photo are exactly the squares the count under it states: the
two are counted from one `UnclearSquares` answer, so they cannot disagree. The badge moved into a
shared composable for the two screens rather than being drawn twice.

**Every square of the overlay is announced**, with its name, its piece or emptiness, and whether it
is unclear. The photo's note says it carries the pieces that were read; the ghost images and the badge
are decoration, because the square's words are what a screen reader hears.

A read of an empty board draws no ghost and announces every square as empty, which stays visibly
different from **No Board Found** and **Unreadable Board**, whose bodies are unchanged. The fallback
for a photo that cannot be decoded is unchanged too: the board of pieces still appears and still names
each of its squares, so a broken photo never leaves a blank screen.
