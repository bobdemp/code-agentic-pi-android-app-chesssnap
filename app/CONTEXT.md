# ChessSnap

An Android app that reads a chess position from a photograph or a gallery image, shows it on an editable board, and exports it in a form other chess tools can open.

## Language

### The position

**Position**:
The chess facts the app holds about one moment: which piece stands on each square, whose turn it is, and the declared castling, en passant and move-counter fields. A Position is not a game: it carries no move history.
_Avoid_: game, board state, setup, gamestate

**Board**:
The 8×8 grid of squares a Position is laid out on: what the camera saw and what the screen shows.
_Avoid_: grid, snapshot, image

**Square**:
One of the 64 places on the Board, named in algebraic notation (`a1`–`h8`).
_Avoid_: cell, tile, index

**Side to move**:
Which colour moves next in the Position. Read from nothing: the owner of the Position declares it.
_Avoid_: turn, player, active colour

**Castling rights**:
For each colour, whether its king and each rook may still castle. Declared, never recognised, because a photograph cannot show whether a king has moved.
_Avoid_: castling availability, castle flags

**En passant target**:
The square a pawn crossing it could be captured on, or none. Declared, never recognised.
_Avoid_: en passant square, ep

**Declared field**:
A field of a Position that the owner states rather than the Recogniser reading it: side to move, castling rights, en passant target, and both move counters. Declared fields default to the empty FEN values rather than being guessed.
_Avoid_: metadata, extras, options

**Illegal Position**:
A Position that could not have arisen in a real game: two kings of one colour, nine pawns, the side not to move in check, and so on. The app may warn about one; it must never refuse to hold or export one.
_Avoid_: invalid board, broken position, error state

### Reading the picture

**Scan**:
One photograph, gallery image or screenshot chosen by the owner, and the read of a Position from it. A
Scan is read again, inside an adjusted Outline, without becoming a different Scan.
_Avoid_: capture, shot, upload, import

**Physical board**:
A Board whose pieces stand on a table, as a camera or a gallery image saw them: three-dimensional pieces
that can lean, overlap or stand behind one another.
_Avoid_: real board, wooden board, camera board

**Digital board**:
A Board drawn by a chess app or site, arriving as a screenshot: flat, upright, with no perspective and no
overlap.
_Avoid_: online board, screen board, virtual board

**Recogniser**:
The component that turns a Scan into a Recognition result. Everything about boards, squares and pieces passes through it, so the rest of the app never knows how a position was read.
_Avoid_: detector, model, ML, classifier, engine

**Weights**:
The files the Recogniser reads a Scan with, and the only ones the app has: one places the board's four corners, one decides whether a square holds a piece at all, and the other names the piece. All are committed to this repository, so every build carries them into its APK; their provenance, the licence of the data that trained them, the attribution that data requires and their pins are in the Licence notice.
_Avoid_: model, checkpoint, ML files, assets

**Classifier**:
One of the two parts of the Recogniser that reads squares with the Weights: the occupancy classifier says whether a piece is there, the piece classifier says which. A classifier is never the Recogniser itself.
_Avoid_: model, network, engine

**Recognition result**:
What a Scan produced. It is one of three things: **No Board Found** (no chessboard in the picture), **Unreadable Board** (a board is there, but its outline or grid could not be established), or a **Board Read** (64 squares read, each with a confidence).
_Avoid_: prediction, inference, output

**Board Read**:
A successful recognition: a piece or an empty square for each of the 64 squares, a per-square **Confidence**, and the **Orientation** the board was read in. A Board Read carries no provenance: whether it was read from the photo or scripted by a build with no Weights is a fact about the build, and the screens are told it rather than reading it off the result.
_Avoid_: success, match, hit

**Stand-in board**:
The board a build with no Weights answers every Scan with: scripted, never read from the photo. Confirm says on screen that what it shows is a stand-in rather than a read, so a mis-provisioned build is visible instead of looking like a Recogniser that reads nothing.
_Avoid_: fake board, dummy board, placeholder, sample board

**Confidence**:
How sure the Recogniser is about one square. It never gates anything on its own; it points the owner at the squares most likely to be wrong.
_Avoid_: score, probability, certainty

**Unclear square**:
A square read with a Confidence below half: a guess rather than a reading. The app counts them and points its owner at them, one at a time; being unclear never changes the Position.
_Avoid_: low-confidence square, uncertain square, doubtful square

**Orientation**:
Which way round the Board is read: where White's first rank sits in the picture. A photograph cannot settle it, so it is proposed and always changeable.
_Avoid_: rotation, flip, perspective

**Outline**:
The Board's four corners in the picture, each stated as a fraction of the photo. The Recogniser proposes an Outline in every Board Read, Confirm draws it over the photo, and the owner can move its corners and have the Scan read again inside it. An Outline is geometry, not pixels: adjusting it never edits the photo.
_Avoid_: quad, crop, rectangle, selection

**Ghost piece**:
The semi-transparent sprite of a piece a Board Read put on a square, drawn over the photo in that
square's cell so the photo's own piece stays visible and the two can be compared. There is one per
read square, placed from the read's own Outline and Orientation, and a square the read was unsure
about carries the editor's marker as well.
_Avoid_: ghost overlay, sprite, shadow piece

**Adjust**:
To move an Outline's corners, and so read the Scan again inside them. It is what rescues a Scan whose board the Recogniser placed wrongly or could not find at all. Adjusting is not a Correction: a Correction changes a Board after it has been read, while Adjust happens before the read that produces one.
_Avoid_: crop, edit image, retry, recapture

**Correction**:
An edit the owner makes to a Board after a Scan: changing a square's piece, moving one, clearing one, or flipping the Orientation. Moving the Outline is an Adjust, and comes before the read, not after it.
_Avoid_: fix, adjustment, tweak, edit

**Brush**:
What the editor will put on the next square tapped: one of the twelve pieces, the empty brush that clears, or no Brush at all, which only points at the square. A Brush is sticky — it stays chosen until another is — so placing several of the same piece is one pick.
_Avoid_: tool, mode, cursor, selection

**Fixture board**:
A board whose Position is known, kept in the repository to measure how accurately the Recogniser reads:
a photograph of a real board, or a Digital board. Photographs and Digital boards are scored by the same
rules in the same report. Accuracy is reported, and the per-fixture floors sit below the lowest row the
board has been measured at — the row is a range, because the detector's scores move in the last place with
the arithmetic the machine does (ADR-0021) — so a regression fails without ordinary classifier variation
doing so; the owner's bar is never a build gate.
_Avoid_: test image, sample, dataset

**Owner's fixture set**:
The fixture boards the owner supplied — photographs of their own boards, and screenshots of Digital boards
from the lichess app — each recorded with who supplied it, what it shows, what permission it was supplied
under, the expected FEN we labelled and the owner approved, with the owner's piece set recorded alongside
them. The owner's bar is measured on this set alone; a board in it is measured, and trained on only when
its provenance records written permission.
_Avoid_: owner dataset, validation set, customer photos

**Held-out draft**:
The twenty photographs of the owner's own boards that issue #65 keeps out of training as the measurement,
staged in the fixture set's tooling while the expected FENs and their labels do not exist yet. Each records
the piece set it uses, what a labeller must know about it, and the facts still missing; the photographs not
among the twenty are the **reserve**, each with the reason it is not measured on written beside it. The
owner's written permission for the twenty-eight photographs is recorded beside them in
`tools/owner-fixtures/permission.md`, measurement-only: these twenty are measured, and never trained on. A board leaves the draft by **promotion** into the owner's fixture set, which is the record the
accuracy report scores and the corpus builder keeps out of training. The twelve-class boxes are planned to
be staged with the corpus's measurement split — a split the build does not write yet — because they are the
whole-board detector's ([#62](https://github.com/bobdemp/code-agentic-pi-android-app-chesssnap/issues/62))
annotation rather than the report's FEN.
_Avoid_: test set, pending set, temporary fixtures

### Getting it out

**Export**:
A Position written in a notation another tool can open. The app exports two: FEN, and PGN carrying the Position with no moves.
_Avoid_: save, output, download, share

**FEN**:
The standard single-line notation for a Position: piece placement, side to move, castling rights, en passant target, halfmove clock, fullmove number.
_Avoid_: position string, fen string

**PGN**:
The standard notation for a chess game. A Position exports as a PGN with the position in its tags and no moves at all.
_Avoid_: game file, pgn file

**Share sheet**:
The Android chooser an Export leaves through. The app writes nothing to storage and uploads nothing anywhere.
_Avoid_: save dialog, export dialog

**Licence notice**:
The record of every third-party component and model the app ships, its licence, and where it came from. Shown in the app and committed to the repository.
_Avoid_: credits, attributions, legal page
