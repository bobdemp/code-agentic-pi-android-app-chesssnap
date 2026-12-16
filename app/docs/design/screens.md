# ChessSnap — UI mocks (wireframes)

Four screens, plus one adjustment that opens over Confirm, plus one legal record that is read rather
than designed: the Licence notices screen (note under Export). These are structure, not styling: the
app has one look, taken from Chesspector's dark interface with the reference board's blue in place of
its green, and the board itself wears the owner's artwork (ADR-0014). Each screen is one composable and
should be built to these wireframes; rendered screenshots for the client land in this directory once
the shell exists.

## 1. Capture

```
┌────────────────────────────────┐
│  ChessSnap                     │
├────────────────────────────────┤
│                                │
│   ╭──────────────────────────╮ │
│   │                          │ │
│   │   live camera preview    │ │
│   │   + board guide frame    │ │
│   │                          │ │
│   ╰──────────────────────────╯ │
│   "Fill the frame with the     │
│    board"                      │
│                                │
│      ╭───────╮  ╭───────╮      │
│      │ ◉     │  │ ▣     │      │
│      │ Shutter│ │ Gallery│      │
│      ╰───────╯  ╰───────╯      │
└────────────────────────────────┘
```

States: permission not yet asked · permission denied (with "Open settings") · camera unavailable (gallery-only) · working (spinner over the last frame).

## 2. Confirm board

```
┌────────────────────────────────┐
│  ‹   Looks right?              │
├────────────────────────────────┤
│                                │
│   ┌──────────────────────────┐ │
│   │  photo with the detected │ │
│   │  board quad in corners,  │ │
│   │  the 8×8 grid drawn over │ │
│   │  it, and the read's      │ │
│   │  pieces as semi-         │ │
│   │  transparent ghosts in   │ │
│   │  the squares they were   │ │
│   │  read from.  ? = unclear │ │
│   └──────────────────────────┘ │
│                                │
│  (White at the bottom) (White  │
│            at the top)         │
│                                │
│   ⚠ 9 squares were unclear     │
│                                │
│   ╭──────────────╮             │
│   │ Adjust board │             │
│   ╰──────────────╯             │
│                                │
│   ╭──────────╮  ╭───────────╮  │
│   │ Retake   │  │ Use board │  │
│   ╰──────────╯  ╰───────────╯  │
└────────────────────────────────┘
```

The two readings of the Orientation are offered as the choice above instead of the **Rotate** and
**Flip** buttons Issue #54 took out (ADR-0009): *White at the bottom* and *White at the top*, the
chosen one outlined in the board's selection blue, announced as selected. The board is only renamed by
that choice, so the photo and its ghosts stay where they are; what the screen says the read is, is now a
state the owner can see and answer rather than a caption beside two words for turning it.

The ghosts are one per square of the read, positioned from the read's own Outline and Orientation and
drawn through the same fitted rectangle as the grid and the outline, so choosing the other reading
renames every square of the read without moving the ghost in the cell it was read from. Each is drawn at
half opacity, so the photo's own piece stays visible underneath it, because comparing the two is the
point. A square the read was unsure about carries the editor's **?** badge (wireframe 3) as well as the
words, and the badges on the photo are the count the line below states. Every square is announced with
its name, its piece or emptiness, and whether it is unclear, so a read can be checked without sight. A
read of an empty board draws no ghost and says so square by square, which is a different body from
either failure below.

Two other bodies, same frame:

- **No Board Found** — "We couldn't find a chessboard in this photo." + Adjust board / Retake / Choose another.
- **Unreadable Board** — "We found a board but couldn't read its squares. Try again with the whole board in frame and less glare." + Adjust board / Retake / Choose another.

All three bodies also offer **Adjust board** (ADR-0013) above their other actions: a Board Read starts
from the outline it found, a failure from a tenth of the photo inset. It opens the adjustment below.

A build that carries no recogniser weights says so on the Board Read body, above the photo: "Stand-in
board: this build carries no recogniser weights, so this board is a stand-in rather than a read of your
photo." It is the one state where the board on screen is not a reading, and it has to be visible where
the read is checked, or a mis-provisioned APK looks like a recogniser that reads nothing (ADR-0010).

## 2a. Adjust board

```
┌────────────────────────────────┐
│      Adjust the board          │
├────────────────────────────────┤
│  Drag the four corners onto    │
│  the corners of the board.     │
│                                │
│   ┌──────────────────────────┐ │
│   │ ⬤   photo with the board │ │
│   │     outline drawn over   │ │
│   │     it, a handle at each │ │
│   │     corner               │ │
│   │                    ⬤     │ │
│   │  ⬤                       │ │
│   │                    ⬤     │ │
│   └──────────────────────────┘ │
│                                │
│   ╭──────────╮  ╭───────────╮  │
│   │ Cancel   │  │ Read board │ │
│   ╰──────────╯  ╰───────────╯  │
└────────────────────────────────┘
```

Each handle is dragged onto its corner of the board, or nudged with the screen reader's four actions.
**Read board** reads the same photo again inside the outline; **Cancel** goes back to the read that was
there. An outline whose corners cross says so and cannot be read. A photo that cannot be decoded says
so and leaves only Cancel.

## 3. Board editor

```
┌────────────────────────────────┐
│  ‹  Edit Board              ⇋  │
├────────────────────────────────┤
│                                │
│    a  b  c  d  e  f  g  h      │
│   ┌─────────────────────────┐  │
│ 8 │♜ ♞ ♝ ♛ ♚ ♝ ♞ ♜           │ 8│
│ 7 │♟ ♟ ♟ ♟ ♟ ♟ ♟ ♟           │ 7│
│ 6 │· · · · · · · ·           │ 6│
│ 5 │· · ? · · · · ·           │ 5│   ? = low confidence
│ 4 │· · · · ? · · ·           │ 4│
│ 3 │· · · · · · · ·           │ 3│
│ 2 │♙ ♙ ♙ ♙ ♙ ♙ ♙ ♙           │ 2│
│ 1 │♖ ♖ ♖ ♖ ♖ ♖ ♖ ♖  (white) │ 1│
│   └─────────────────────────┘  │
│    a  b  c  d  e  f  g  h      │
│                                │
│   Who's Turn [White][Black]  [ Next Unknown › ]│
├────────────────────────────────┤
│  Piece palette (sticky)        │
│  ╭──╮╭──╮╭──╮╭──╮╭──╮╭──╮╭──╮ │
│  │♔ ││♕ ││♖ ││♗ ││♘ ││♙ ││  │ │
│  ╰──╯╰──╯╰──╯╰──╯╰──╯╰──╯╰──╯ │
│  ╭──╮╭──╮╭──╮╭──╮╭──╮╭──╮╭──╮ │
│  │♚ ││♛ ││♜ ││♝ ││♞ ││♟ ││␡ │ │
│  ╰──╯╰──╯╰──╯╰──╯╰──╯╰──╯╰──╯ │
│  [            Clear           ]│
├────────────────────────────────┤
│  [ Clear board ]    [ Export ] │
└────────────────────────────────┘
```

Gestures: tap a square then a palette piece to place it (sticky — repeated taps place the same piece) · drag a piece to another square · drag a piece off the board to delete it · long-press to clear a square · flip in the top bar.

**Flip** looks at the same Position from the other side: the pieces move on screen and the file and rank
coordinates change to name the squares the other way round, while the Position itself is untouched.
Rotate is not offered here, nor on Confirm: on a board seen from above the two words mean one
Correction, and one word is enough — and Confirm names the reading itself instead (Issue #54, ADR-0009).
**Who's Turn** declares the side to move as two choices, **White** and **Black**; the chosen one is
outlined in the board's selection blue, so the declaration is the board's own colour rather than a
button that turns underneath its label. **Next Unknown** follows the side-to-move control in the status
line, and with every square settled the line carries that control alone. The status line says nothing
about how many squares are unclear or which one the walk is on: the "?" marks and the selection ink on
the square the walk moved to carry that on the board itself, so the line says nothing that could resize
the board above it — which takes whatever room the rest of the screen leaves — as the walk moves
(Issues #53, #59). At a large system font the two controls wrap onto a second line rather than leaving
the screen. **Clear** is the empty brush, and **Clear board** empties every square without touching the
side to move or the Orientation. The palette is the only other action on the board: there is no Initial
position reset and no Position details screen
(see [ADR-0011](../adr/0011-the-editor-corrects-one-position-and-settles-what-it-touches.md) and
[ADR-0012](../adr/0012-declared-fields-are-declared-in-one-form-and-export-shows-what-leaves.md)).
**Export** carries the Position out as FEN and as PGN, and neither notation is a route to the other.

## 4. Export

```
┌────────────────────────────────┐
│  ‹  Export                     │
├────────────────────────────────┤
│  FEN                           │
│  ┌──────────────────────────┐  │
│  │ rnbqkbnr/pppppppp/8/8/…  │  │
│  │ w - - 0 1                │  │
│  └──────────────────────────┘  │
│  [ Copy ]  [ Share… ]          │
│                                │
│  PGN (position, no moves)      │
│  ┌──────────────────────────┐  │
│  │ [SetUp "1"]              │  │
│  │ [FEN "rnbqkbnr/…"]       │  │
│  │ *                        │  │
│  └──────────────────────────┘  │
│  [ Copy ]  [ Share… ]          │
│                                │
│  Licence notices ›             │
└────────────────────────────────┘
```

The two payloads are shown in full, never truncated, because the owner has to be able to check what leaves the phone.

**Licence notices** is not wireframed: it renders `app/docs/THIRD-PARTY-NOTICES.md` — the generated
component table and the hand-maintained model section — as headings, paragraphs and rows, with a way
back and nothing to decide. Export's **Licences** row is its way in, and the same screen opens from
**Licences** in Capture's top bar: a legal record should be readable before a photograph is taken, as
well as from the Position it belongs to. Both open it over the screen the owner is on and come back.
