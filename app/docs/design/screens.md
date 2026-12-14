# ChessSnap — UI mocks (wireframes)

Five screens, plus one adjustment that opens over Confirm, plus one legal record that is read rather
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
│   │  board quad in corners   │ │
│   │  and the 8×8 grid drawn  │ │
│   └──────────────────────────┘ │
│                                │
│   [ ⟳ Rotate ]   [ ⇋ Flip ]    │
│                                │
│   ⚠ 9 squares were unclear     │
│                                │
│   ╭──────────╮  ╭───────────╮  │
│   │ Retake   │  │ Use board │  │
│   ╰──────────╯  ╰───────────╯  │
└────────────────────────────────┘
```

Two other bodies, same frame:

- **No Board Found** — "We couldn't find a chessboard in this photo." + Adjust board / Retake / Choose another.
- **Unreadable Board** — "We found a board but couldn't read its squares. Try again with the whole board in frame and less glare." + Adjust board / Retake / Choose another.

All three bodies also offer **Adjust board** (ADR-0013) above their other actions: a Board Read starts
from the outline it found, a failure from a tenth of the photo inset. It opens the adjustment below.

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
│  ‹  Correct the board   ⟳ ⇋   │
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
│   [ Next unclear › ]  [ White  │
│                        to move ]│
├────────────────────────────────┤
│  Piece palette (sticky)        │
│  ╭──╮╭──╮╭──╮╭──╮╭──╮╭──╮╭──╮ │
│  │♔ ││♕ ││♖ ││♗ ││♘ ││♙ ││  │ │
│  ╰──╯╰──╯╰──╯╰──╯╰──╯╰──╯╰──╯ │
│  ╭──╮╭──╮╭──╮╭──╮╭──╮╭──╮╭──╮ │
│  │♚ ││♛ ││♜ ││♝ ││♞ ││♟ ││␡ │ │
│  ╰──╯╰──╯╰──╯╰──╯╰──╯╰──╯╰──╯ │
├────────────────────────────────┤
│  [ Initial position ] [ Clear ]│
│  [ Position details ] [ Export ]│
└────────────────────────────────┘
```

Gestures: tap a square then a palette piece to place it (sticky — repeated taps place the same piece) · drag a piece to another square · drag a piece off the board to delete it · long-press to clear a square · rotate and flip in the top bar.

The bottom row is the two ways on from the board: **Position details** declares what a photograph
cannot show, and **Export** carries the Position out as FEN and as PGN. The mock above says `FEN…`; the
screen says Export because both notations are offered there, and neither is a route to the other.

## 4. Position details

```
┌────────────────────────────────┐
│  ‹  Position details           │
├────────────────────────────────┤
│  Side to move                  │
│    ( ) White   ( ) Black       │
│                                │
│  Castling rights               │
│    [x] White O-O   [x] White   │
│                     O-O-O      │
│    [ ] Black O-O   [ ] Black   │
│                     O-O-O      │
│                                │
│  En passant target             │
│    ( ) None    ( ) Square ▾    │
│                                │
│  Halfmove clock    [ 0     ]   │
│  Fullmove number   [ 1     ]   │
│                                │
│  ⚠ This position has 3 white   │
│    pawns … (advisory only)     │
│                                │
│  ╭──────────────────────────╮  │
│  │         Done             │  │
│  ╰──────────────────────────╯  │
└────────────────────────────────┘
```

Every field here is declared, not recognised, and defaults to the empty FEN values. The advisory line appears only for an Illegal Position, and never disables Done or Export.

## 5. Export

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
