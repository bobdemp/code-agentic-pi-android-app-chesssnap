# The owner's own boards are a traceable fixture set, and the bar is measured on them

Issue #42 asks for the owner's own boards to join the fixture set — 10–20 photographs of their own boards
and 2–3 screenshots from the lichess app, each with source, author, permission and an expected FEN that we
labelled and the owner approved — with the owner's piece set recorded alongside them, per-fixture floors
below the measured values, and the owner's bar measured on that set in the report, never in a build gate.

The ticket said it was waiting on the owner for those files, and it still is: the repository holds **one**
owner-supplied board (`example_pics/ChessBoard1.jpeg`, issue #29) and the **owner's piece set** (the
artwork from issue #30, ADR-0014), and nothing else. So this decision builds the owner's fixture set as a
record, puts the board we have in it, measures the bar on it, and names what is still awaited. No board is
invented to fill a count, no provenance is assumed, and no approval is recorded that the owner has not
given.

## The decision

**The owner's boards are their own manifest, with provenance as data.** `tools/owner-fixtures/manifest.json`
holds one entry per board, each recording:

- the bytes, pinned by SHA-256 (`file`, `sha256`);
- what the board is (`shows`, `kind`: `photograph` or `screenshot`);
- who supplied it and how (`provenance.taken_by`, `supplied_via`);
- what it was supplied under (`provenance.permission`) and what it may be used for
  (`provenance.training`, `training_note`, and `written_permission` when training is permitted);
- the expected FEN and its label (`fen`, `label.labelled_by`, `labelled_on`, `note`,
  `approved_by_owner`);
- an `outline` when the Recogniser's automatic outline is refused and the owner's Adjust is what reads it
  (ADR-0016).

The set also records the **owner's piece set** — the twelve piece sprites and two square tiles the app
draws a Board with, the artwork the owner supplied in issue #30 (ADR-0014), pinned file by file — so the
boards the owner supplied and the pieces the app draws them with are one record. It is the one piece set
the owner has supplied; the wooden set in the photographed board, and the set the owner uses on lichess,
are not recorded yet and wait on the owner saying which set each board uses.
`OwnerFixtures` in test sources is the one reader; `OwnerFixturesTest` checks the provenance, the
labels, the recorded outlines, every pin and the piece set against the repository's bytes.

**Measurement is never training by default.** `provenance.training` is `measurement-only` unless written
permission for training is on file, and a `permitted` fixture cannot be read without the written
permission it rests on recorded in `provenance.written_permission` — the type is the rule, not a note
beside it. `OwnerFixtures.trainable` is the only list a training tool may read, and it holds only
fixtures whose training permission is `Permitted` with its written permission recorded, so a
measurement-only board — every board in the set today — cannot become training data by accident.
Measurement is recorded as measurement; a customer's or third party's photograph is measured and never
trained on without written permission.

**The report gains a section for the owner's set, and the bar is measured on it.** `AccuracyReport` now
carries each board's fixture set (`BoardSet.OWNER`, `SPIKE`, `DRAWN`), so the owner's rows are filtered by
what the board is rather than by its name. The report keeps its one table of every board, in one set of
columns, and adds `## The owner's set`: the owner's rows in those same columns, how many expected FENs the
owner has approved, what the set still awaits, which owner boards were read inside the owner's outline
rather than automatically, the worst board, and the bar measured on the owner's set alone — a spike or
drawn board can never move the owner's number. An owner board cannot be reported without that standing
(`AccuracyReport` refuses it), so a number cannot be quoted without saying what it rests on. The bar is
still only a line in the report: no test fails on it.

**Each owner fixture has a floor below its measured row, and the floors are the build gate.**
`OWNER_MEASURED` in `RealBoardRecogniserTest` sets each floor to its own row less a square, as ADR-0016
set the convention for the spike's photographs. A read that falls further is a regression; ordinary
classifier variance is not.

## What the report measures today

`owner-board-01` is the owner's photograph, measured inside the outline the fixture records, because the
Recogniser's automatic fit on it is **Unreadable Board** (ADR-0016):

| Board | Kind | Squares | Pieces | Empty | Unclear | Wrong squares | Read |
|---|---|---|---|---|---|---|---|
| `owner-board-01` | photograph | 52/64 (81.3%) | 18/26 (69.2%) | 34/38 (89.5%) | 11 | 12 | 1546 ms |

Its floor is 51 squares, 17 pieces and 33 empty squares. **The owner's set is below the bar**: 81.3% of
squares right against 94%, and 12 wrong squares on its one board against a limit of two. That is the
answer the report now gives the owner, and it is the truthful one: the app does not yet read the owner's
own board to the bar. The spike's six photographs and the app's drawn Digital boards are unchanged in the
report, and the overview's photograph row now includes the owner's board (7 boards, 399/448 squares).

The report also states, in the same section:

- **Read inside the owner's outline (Adjust):** `owner-board-01`. The automatic read is refused on that
  board, so the row is the read its owner gets and not the automatic one — stated beside it, so the
  owner's row is not mistaken for a like-for-like automatic read of the spike's kind.
- **Expected FENs: 1, labelled by us; approved by the owner: 0.**
- **Still awaited from the owner:** 10–20 photographs of the owner's own boards; 2–3 screenshots from the
  lichess app, with the piece set the owner uses on lichess; the piece set each owner board uses, where it
  is not the artwork the app draws with; the owner's approval of every expected FEN we have labelled.

## What is not closed yet, and why

- **The 10–20 photographs and 2–3 lichess screenshots are not in the repository.** The set holds the one
  owner-supplied board that exists. They join the same manifest, the same report table and the same
  owner's set section when they arrive; the manifest records what is awaited so the gap is visible in
  the report rather than in a comment.
- **No lichess screenshot is drawn to stand in for one.** A board we draw from the app's artwork is a
  Digital board and is reported as one (`app-digital-board-*.jpg`, ADR-0017), but it is not the owner's
  lichess screenshot and not the owner's piece set; lichess's artwork is third-party artwork this
  repository does not commit (ADR-0014, ADR-0015).
- **The owner's approval of the expected FENs is not recorded as given.** The FEN of `owner-board-01` is
  the one labelled by eye from the photo for issue #40 and it is now read from the manifest by both
  `ExamplePhotoTest` and the report, so the two cannot disagree about which board it is. The owner has
  not checked it; the manifest records `approved_by_owner: false` and the report says so.
- **Only the artwork from issue #30 is recorded as the owner's piece set.** It is the one piece set the
  owner has supplied. The photographed board shows a wooden set of its own, and the owner's lichess piece
  set is unrecorded: both wait on the owner saying which set each board uses, and neither is guessed from
  a picture.

## What the owner sees

The accuracy report gains a section headed `## The owner's set` with their own boards, the approval
standing of their expected FENs, what the set still awaits, and the bar measured on their set alone —
never as a build gate. `ExamplePhotoTest` now reads its photograph, outline and expected Position from the
owner's fixture set, so the example photo's acceptance and the report's number are the same record.

## The tests

- `OwnerFixturesTest`: every fixture records who supplied it, what it shows, what permission it was
  supplied under and its expected FEN, with the file's bytes matching the pin; every FEN records who
  labelled it and whether the owner approved it; a recorded outline is four corners inside the picture;
  the owner's piece set is recorded and its files match the artwork the app ships; a measurement-only
  board is recorded as measurement and is never in `OwnerFixtures.trainable`; the owner's photograph is
  measurement-only with no written training permission; the set records what it still awaits.
- `AccuracyReportTest`: the owner's set section is scored in the same columns as every other board, the
  bar on it is measured over the owner's rows alone (a worse spike board does not move it), each kind in
  the owner's set has its own standing, an owner's set that meets the bar says so, an owner's set with no
  board read says the bar is not measured rather than met, and the section states the FEN approvals, what
  is awaited, which boards were read after Adjust, and that the bar is never a build gate.
- `RealBoardRecogniserTest`: the owner's boards are read through the same Recogniser, scored by the same
  columns and asserted against their own floors; `owner-board-01` is read inside its recorded outline and
  the report states the owner's bar measured on the owner's set.
- `ExamplePhotoTest`: the example photo's photograph, outline and expected Position come from the owner's
  fixture set; the automatic read is still Unreadable Board and Adjust still reads the position.
