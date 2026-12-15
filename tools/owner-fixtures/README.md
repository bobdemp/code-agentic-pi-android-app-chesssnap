# The owner's fixture set

The owner's own boards, kept so that "is it good enough?" has an answer the owner can check against the
number they are quoted: at least 94% of squares right and no more than two wrong squares on any one board
(issue #42, [ADR-0018](../../app/docs/adr/0018-the-owners-own-boards-are-a-traceable-fixture-set.md)).

The spike's six CC0 photographs live in [`tools/recogniser-spike/fixtures`](../recogniser-spike/fixtures)
and stay there. This set is the owner's: photographs of their own boards, and screenshots of Digital
boards from the lichess app. Both sets are read by the same Recogniser and scored by the same columns of
the same report (`app/build/recogniser/fixtures.md`), so the two are comparable row for row — but only the
boards recorded here count towards the owner's bar.

## What is in the set today

| What | How many | Where |
|---|---|---|
| Owner photographs | **1** (`owner-board-01`) | `example_pics/ChessBoard1.jpeg` |
| Lichess screenshots | **0** | — |
| Owner's piece set | 12 pieces and 2 square tiles | `app/src/main/res/drawable-nodpi/` |

The piece set recorded alongside the boards is the artwork the owner supplied in issue #30 — the pieces
the app draws a Board with (ADR-0014). Black's six are White's six with the light and the dark ink swapped
(issue #51, [ADR-0020](../../app/docs/adr/0020-the-pieces-are-one-set-of-shapes-inked-twice.md)), so the
set is six shapes in two inkings. It is the one piece set the owner has supplied; the wooden set in the
photographed board, and the set the owner uses on lichess, are not recorded yet and wait on the owner
saying which set each board uses.

The owner's photograph is read inside the outline recorded with it, because the Recogniser's automatic
outline on that photo is **Unreadable Board** ([ADR-0016](../../app/docs/adr/0016-the-outline-is-trusted-or-the-board-is-unreadable.md)).
The report says so beside the owner's rows, so an adjusted read is not mistaken for an automatic one. Its
expected FEN was labelled by us and has **not yet been approved by the owner**: the report states the
approval as awaited rather than claiming it.

**Still awaited from the owner** (`still_awaited` in the manifest):

- 10–20 photographs of the owner's own boards.
- 2–3 screenshots from the lichess app, with the piece set the owner uses on lichess.
- The piece set each owner board uses, where it is not the artwork the app draws with.
- The owner's approval of every expected FEN we have labelled.

A drawn board is not a lichess screenshot and is not put in this set to make a count: the app's own
drawn Digital boards stay in the report as drawn boards, and lichess's artwork is not ours to commit
(ADR-0014, ADR-0015).

## What every fixture records

`manifest.json` holds one entry per board. Every field below is required except `outline`:

| Field | What it states |
|---|---|
| `id` | The name the report scores the board by. |
| `kind` | `photograph` or `screenshot`; the report scores a screenshot as a Digital board. |
| `file` | The board's bytes, named from the repository root so a photograph can stay where it was committed. |
| `sha256` | The bytes the set pinned, checked by `OwnerFixturesTest`. |
| `shows` | What the board is: position, angle, and anything a reader has to know to check the FEN. |
| `fen` | The expected Position. Only piece placement is scored; the declared fields are recorded for completeness. |
| `provenance.taken_by` | Who supplied the board. |
| `provenance.supplied_via` | How it reached the repository (the issue, or the owner's handover). |
| `provenance.permission` | What permission it was supplied under. |
| `provenance.training` | `measurement-only` or `permitted`. |
| `provenance.training_note` | What the board may be used for, in words. |
| `provenance.written_permission` | Required when `training` is `permitted`: the written permission it rests on. |
| `label.labelled_by`, `labelled_on`, `note` | Who labelled the FEN, when, and how it was checked. |
| `label.approved_by_owner` | Whether the owner has approved the FEN; the report states how many have. |
| `outline` | Optional: the corners the owner sets with Adjust, when the automatic fit is refused. |

The set also records the **owner's piece set** (`piece_set`) — the twelve piece sprites and two square
tiles the app draws a Board with, the artwork the owner supplied in issue #30 (ADR-0014) — pinned file by
file, so the boards and the pieces the app draws them with are one record.

## Measurement is not training

`provenance.training` is the only thing that decides whether a board may be trained on:

- **`measurement-only`** is the default and every board in the set today. It is measured, and never
  trained on; measurement is recorded as measurement.
- **`permitted`** requires `provenance.written_permission` to record the written permission. The reader
  refuses a `permitted` fixture without it, so the type cannot stand for a permission nobody wrote down.
  No customer or third-party photograph is trained on without it.

`OwnerFixtures.trainable` is the one list a training tool may read: it holds only fixtures whose training
permission is `Permitted` with its written permission recorded, so a measurement-only board cannot become
training data by accident. Nothing in the repository trains on fixtures today.

## Adding a board

1. Put the file where it belongs (`example_pics/` for an owner-supplied board, or `tools/owner-fixtures/`
   beside this manifest) and take its SHA-256.
2. Add an entry with every required field above. `kind` is `photograph` or `screenshot`; `training` is
   `measurement-only` unless written permission for training is on file, and then `written_permission`
   records it.
3. Label the expected FEN by reading the board, and record who labelled it and when. The owner's approval
   is a separate fact: leave `approved_by_owner` false until the owner has checked the FEN.
4. If the Recogniser refuses the board's automatic outline, record the outline the owner sets with
   Adjust under `outline.corners`, in photo fractions.
5. Add the fixture's floor to `OWNER_MEASURED` in `RealBoardRecogniserTest`: its own row in the report,
   less a square, so a regression fails without ordinary classifier variation flaking the build.
6. Run `./gradlew :app:testDebugUnitTest --tests 'com.chesssnap.recognition.*'` and read
   `app/build/recogniser/fixtures.md`.
