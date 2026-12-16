# The editor corrects one Position, and a square the owner touches is no longer unclear

"Use board" hands the editor the board Confirm is showing, and from that moment there is **one
Position**: the editor holds it, every Correction edits it, and Position details and Export (#10) will
read the same object rather than a copy of what was read. The declared fields stay at their empty FEN
values (ADR-0002) — a Correction here is about placement — and the editor never guesses what a
photograph could not show.

The editor's state is one immutable `BoardEditorState`: the Position, the Orientation it is shown in,
the read's per-square Confidence, the sticky brush and the selected square. Every Correction is a
function of that state and returns the next one, so tap, long press, drag, rotate, the resets and Next
unclear are all tested on the JVM without a screen. The screen is stateless: it renders the state it is
given and hands back the state each Correction makes.

**The brush is what makes correction quick.** It is one of twelve pieces, the empty brush, or no brush
at all — and it stays chosen. Tapping a square then a palette piece places it, and choosing the piece
first and then tapping squares places it on each of them. The palette applies to the square the owner
is **pointing at** — the one they tapped, long-pressed or reached with Next unclear — so the two-step
order the wireframe shows needs no second tap. A drag and the two resets are finished corrections and
leave nothing pointing, so choosing a piece afterwards cannot quietly overwrite what was just moved.
The empty brush clears a square, and a long press clears one square without disturbing the rest, leaving
that square pointing so the right piece can be chosen straight away.

A drag moves a piece to the square it is dropped on, and a drag that leaves the 8×8 grid deletes it; the
arithmetic of "how many squares did that drag cover" is one pure function, so a gesture cannot move a
piece somewhere the tests did not describe.

**Rotate and Flip are one Correction**, as they are on Confirm (ADR-0009): the Orientation, every
square's piece, every Confidence and the en passant target all turn together, so the Position the owner
exports is exactly the board on screen. Turning is a rename, not a rearrangement: the piece the photo
held in a corner stays in that corner. **Initial position** restores the starting placement and **Clear
board** empties every square; both leave the declared fields, the Orientation and the brush as the owner
set them, because they reset the Board and not the owner's declarations.

**A square the owner corrects stops being unclear.** The Confidence pointed at the squares most likely
to be wrong (ADR-0009); a person has now said what is there, so that guess has been answered. Next
unclear steps through the squares still below half confidence, one at a time and round again, so it
visits exactly the squares that are still guesses — and when there are none the affordance is not
offered at all.

**Every gesture has a tap-based equivalent**, because a screen reader cannot long-press or drag: place
a piece with the palette and a tap, move one by placing the brush on the destination and the empty brush
on the source, delete one with the empty brush and a tap. Each square is announced with its name, its
occupant and whether it is unclear; each palette entry says what it places; Next unclear is a button and
the square it moves to is announced.

## Consequences

- The editor has no Position-details or Export step yet: Back returns to Confirm, and #10 continues from
  the same `BoardEditorState.position` this screen edits.
- A Correction is deliberately lossy: settling a square throws away the Confidence that pointed at it,
  so the count of unclear squares only ever falls.
- **Initial position restores the starting placement, not the starting FEN.** The declared fields are
  the owner's statements about the game (ADR-0002), and a Board action does not touch them; Clear board
  empties every square and leaves them alone too. If a future screen wants a whole-Position reset it has
  to ask for one explicitly, because silently discarding a declaration is the kind of guessing the
  declared fields exist to prevent.
- **Rotate and Flip are named for the board, not the screen.** They do the same Correction on Confirm and
  in the editor, so the two screens share one pair of labels and descriptions rather than two copies.
- A drag is measured in whole squares from the square it started on, so it cannot start on an empty
  square and it needs the grid to have been measured; before that, the piece stays put.
- The editor's state lives in composition, like the Scan→Confirm state: turning the phone starts again
  at Capture until something claims a ViewModel.
- Back leaves the editor for Confirm and discards the corrections, because Confirm's board is the source
  of truth for "Use board". Once the editor has a forward path (Position details, Export), Back must not
  be the only way out of it.
- Turning the Board after fields have been declared turns the en passant target too, which is the same
  rename applied to every square. Castling rights and the side to move do not depend on the way round
  the board is shown and are left alone.

## Amendment (2026-12-14): the editor keeps Flip, Clear board and the side to move

Issue #32 edited the board screen down. **Rotate is gone from the editor**: on a board seen from above it made the same
Correction as Flip (ADR-0009), and the two buttons were one action under two words. **Initial position
is gone** with it: Clear board is the reset the owner needs, and it still leaves the declared fields and
the Orientation as they were. **Flip** now turns the view, not the Position: the Orientation changes, so
the pieces move on screen and the file and rank labels name the squares the new way round, while every
piece stays on its algebraic square and Export carries the same Position. This is the correction Issue
#32 asked for, and it departs from the earlier consequence that the editor receives a board whose
squares were renamed by Confirm's turn: Confirm still chooses the reading it hands on (ADR-0009), and
the editor only looks at that corrected Position from the other side.

The editor now also declares the **side to move**, with one button labelled **White to move** or
**Black to move** — the Turn with White or Black control — that names the colour whose move is next and
turns with the other colour. That is a declared field (ADR-0002), not a Correction: it changes
nothing about the placement, the Orientation or the brush, and it is the one declaration the collapsed
screen still offers. It lives on `BoardEditorState` (`declareSideToMove`) so the side to move the owner
sees is the side to move Export writes.

The orientation caption and the "No squares to check" sentence are gone. The count of unclear squares is
shown only while there are some, and the line under the board carries the Turn with White or Black button
either way. The empty brush is still the domain's **empty brush**, but its palette label is now **Clear**,
which is the word the owner reaches for; a square's long press and the Clear brush remain the two ways to
empty one square.

## Amendment (2026-12-15): Who's Turn is two choices, and it comes before Next unclear

Issue #52 changed the side to move from one button that turned with the other colour into **Who's
Turn**: a label followed by a **White** and a **Black** choice. Naming both colours says what the
alternatives are instead of leaving the owner to infer the other one from the current label, and the
chosen colour wears the board's selection ink — the brighter cyan, outlined around a blue-tinted chip
(ADR-0014) — so the declaration is seen rather than read. The two choices are radio buttons in one
`selectableGroup`, so a screen reader hears each one as selected or not instead of a button whose label
changes underneath it. `declareSideToMove` is unchanged: the declaration still touches nothing but the
Position's side to move, and it is still the only declared field the editor offers.

The status line is reordered as the issue also asked: **Who's Turn** comes first and **Next unclear**
sits at the far end. The count of unclear squares still sits under them, Next unclear is still absent
when every square is settled, and the square it moves to is still announced. The line is a `FlowRow`, so
the largest system font wraps a control onto a second line instead of pushing Next unclear off the edge.
**Who's Turn** is the owner's label on the screen for the declared **Side to move** (`app/CONTEXT.md`),
not a new name for the domain field.

## Amendment (2026-12-15): the status block keeps the room it needs, so the board does not jump

Issue #53 shows the editor before and after **Next unclear** named a square: the words "b6 is still to
check" filled the line under the count, the board above it was given less room, and the whole screen
moved. The board takes whatever room the rest of the screen leaves (`Modifier.weight(1f)`), so any
status text that comes and goes resizes it. The status block now keeps the square's line open while any
square is unclear — `minLines = 1` on a `Text` that is empty when there is nothing to name — so walking
the unclear squares changes only the words. The count and that line still go together when the last
square is corrected: the board taking the room back at the end of the walk is the block's one deliberate
change of height, and it is the owner's own finishing move rather than a line appearing underneath them.
The screen tests hold the board, the count and the palette to the same bounds across the walk, at the
normal and the largest system font.

## Amendment (2026-12-15): the editor's Flip is the app's only one

Issue #54 took **Rotate** and **Flip** out of Confirm (ADR-0009), so the consequence above that "the two
screens share one pair of labels and descriptions rather than two copies" no longer holds: **Flip** is the
editor's alone, and it still does here what it did after Issue #32 — it looks at the same Position from the
other side without renaming a square, because the editor's board is drawn rather than photographed and the
pieces visibly move. Confirm names the reading it hands on instead. The two screens' controls were moved
into one shared `BoardChoice`, which is the only thing they still have in common: a named alternative the
chosen one wears the board's selection blue on.

## Amendment (2026-12-16): the count and the name are gone, and the control is Next Unknown

Issue #59 shows what Issue #53 left on the screen: a count of unclear squares, and under it the words
"b8 is still to check". Both told the owner what the board already showed — a "?" on every square the
read was unsure about, and the selection ink on the square the walk is on — and both took room from the
board to do it. **Both lines are gone**, and the reserved line that kept the block's height steady is
gone with them: the status line is now the two controls and nothing else, so its height depends on how
many rows they need and on nothing the walk says. The change of height Issue #53 accepted at the end of
the walk — the board taking room back when the last unclear square is settled — is gone at the normal
type scale, because there is no longer a count and a line to take away. At the largest scale it survives
in another form: the two controls wrap onto two rows, and the control leaving at the end of the walk
takes that row with it. Walking the squares themselves still moves nothing at any scale, which is what
Issue #53 was about; only a control that is no longer offered can resize the board now.

This amendment supersedes the promises above, and the 2026-12-15 amendment's reserved line with them:
the count no longer sits under the controls, the line under it no longer names the square, and the square
the walk moves to is no longer announced (see below).

The control is labelled **Next Unknown** (Issue #59), the owner's word for it, exactly as **Who's Turn**
is the owner's word for the declared Side to move: the domain keeps **Unclear square**, `unclearSquares`
is still what the state computes, and it is still what decides whether the control is offered at all. The
string resources keep the domain's name in their keys and carry the owner's words in their values. The
description repeats the label, because it — not the label — is the button's name to a screen reader.

**The walk is shown, not spoken.** The count and the square's name were live regions, so a screen reader
heard the walk move; the status line announces nothing now. A screen-reader owner finds the square by the
description every square already carries ("b8, black rook, unclear") and by the selected state it wears.
If the move should be heard again it belongs on the control — a `stateDescription` naming the square the
walk is on — rather than on a line that costs the board room.

Confirm still states the count of unclear squares (ADR-0009): that screen is where a read is judged, while
the editor is where it is corrected and there the board is what the owner reads.
