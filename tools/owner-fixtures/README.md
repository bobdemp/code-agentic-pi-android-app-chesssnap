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
| Owner photographs held out for issue #65 | **20** drafted, **13** held back | `my_example_pics/` |
| Lichess screenshots | **0** | — |
| Owner's piece set | 12 pieces and 2 square tiles | `app/src/main/res/drawable-nodpi/` |

The twenty held-out photographs are a [draft](#the-twenty-held-out-photographs-65), not fixtures: they are
not in the manifest until the owner's written permission and the labels arrive, so the report does not
score them yet and nothing can train on them.

The piece set recorded alongside the boards is the artwork the owner supplied in issue #30 — the pieces
the app draws a Board with (ADR-0014). Black's six are White's six with the light and the dark ink swapped
(issue #51, [ADR-0020](../../app/docs/adr/0020-the-pieces-are-one-set-of-shapes-inked-twice.md)), so the
set is six shapes in two inkings. It is the one piece set the app draws with. The wooden set in the
photographed boards is recorded in the draft with twelve reference photographs of its own
([`piece-set/`](piece-set/), each piece from above and from the side, named by the owner): pawn is the
small ball, rook the squat flat-topped piece, knight the horse head, bishop the slim mitre, **king the wide
flat crown and queen the smooth ball finial**. The owner's own names are what settle the tall three — from
above they are close enough in silhouette that a labeller needs the reference beside them. The owner
has confirmed it in words — "yes the pieces and board are wooden" — which the draft records in the set's
`confirmation`: who said it, when, through which issue, and the words themselves, because a confirmation
nobody can quote is a confirmation nobody gave. The set the owner uses on lichess is not recorded yet.

The owner's photograph is read inside the outline recorded with it, because the Recogniser's automatic
outline on that photo is **Unreadable Board** ([ADR-0016](../../app/docs/adr/0016-the-outline-is-trusted-or-the-board-is-unreadable.md)).
The report says so beside the owner's rows, so an adjusted read is not mistaken for an automatic one. Its
expected FEN was labelled by us and has **not yet been approved by the owner**: the report states the
approval as awaited rather than claiming it.

**Still awaited from the owner** (`still_awaited`, the same list in the manifest and in the draft — the
check refuses the two disagreeing):

- The owner's approval of every expected FEN we label for them.
- 2–3 screenshots from the lichess app, with the piece set the owner uses on lichess.

The owner's confirmation of the piece set is no longer on that list: they gave it, and the draft's
`piece_sets` says so. A draft whose piece set is confirmed records the confirmation, and one whose set is
not says in `still_awaited` that the confirmation is owed — whichever way the owner answers, the two
records agree (`held_out.py` refuses the disagreement).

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

## The twenty held-out photographs (#65)

Issue #65 asks for twenty photographs of the owner's own boards in the corpus as a held-out measurement
split, never trained on, annotated across the twelve piece classes, with the owner's written permission
recorded beside them. Thirty-three photographs were supplied in `my_example_pics/`; twenty are held out
and thirteen are held back. Both halves are staged in [`held-out.json`](held-out.json), which is a **draft**:
the manifest is what the report scores and what the corpus builder reads to keep measurement boards out of
training, and a board without permission or a FEN must not reach it.

| Field | What it states |
|---|---|
| `ids` | The twenty by name, `owner-board-02` … `owner-board-21`: what makes a promoted board one of the twenty wherever its photograph ends up, and what stops a different photograph being promoted in its place. |
| `id` | On a board: one of those names. |
| `kind` | `photograph`: all twenty are photographs of a Physical board. |
| `file` | The photograph where it was committed, in `my_example_pics/`. |
| `sha256`, `pixels` | The bytes and the size the draft pins, checked against the file. |
| `piece_set` | The set the board uses, by name, pointing at `piece_sets`, which also records the reference photographs that fix which shape is which. |
| `shows` | What the board is: the angle, the piece count, and every trap a labeller has to know — the fold seam, an off-board piece, glare, a piece tipped over. |
| `pending` | `fen` and `label`: what promotion still supplies, the permission having been written. `provenance.permission` is awaited only until `permission` records it. |
| `held_back_because` | On a `reserve` entry only: why that photograph is not being measured on. |

A top-level `permission` block records the owner's written permission — who granted it, how it reached the
record, the date, what it covers, its training permission, and the statement quoted word for word from the
file that holds it. Its presence is what takes `provenance.permission` off every board's `pending`; a
board that still awaits a permission already on file is refused.

Nothing in the draft may carry `provenance`, `fen`, `label` or `outline`: the check refuses it, so a draft
can never stand for a permission nobody wrote down or a position nobody labelled.

**The boxes are not the manifest's.** Issue #65 also asks for a box around every piece across the twelve
classes, and that is a different measurement from the FEN the report scores: the FEN says which square a
piece is on, the boxes say where the piece is in the picture, in the format the whole-board detector
([#62](https://github.com/bobdemp/code-agentic-pi-android-app-chesssnap/issues/62)) is trained in. So the
draft records them in an `annotation` block — the twelve classes in the corpus's order, what one box is,
whose work it is, where they are, and why they are not a manifest field — with `state` `done` and
`evidence` naming the file that holds them.

They are placed: a twelve-class COCO file,
[`tools/detector-corpus/held-out-annotations.json`](../detector-corpus/held-out-annotations.json), derived
from the positions read off the photographs
([`held-out-readings.json`](../detector-corpus/held-out-readings.json)) and staged with these photographs
into the corpus's `measurement/` split when it is built. A box is the square a piece stands on, mapped
through corners fitted to that board's own square lines, so the annotation says *which square holds which
piece* — 385 boxes over the twenty, from three pieces to thirty-two. The corners, the fit and its evidence
are the corpus tooling's business and are written down in
[its README](../detector-corpus/README.md#the-boxes-a-square-through-corners-that-follow-the-squares);
what matters here is that the boxes no longer wait on anyone. The fixture contract has no `boxes` field
and this record does not invent one — the boxes belong with the corpus that reads them, not in the app's
fixture set. A finished annotation cannot be claimed without naming the file: `state` `done` requires
`evidence`, and the check refuses `done` when that file is not there.

[`held_out.py`](held_out.py) holds the draft to every promise a machine can keep, and its
[tests](tests/test_held_out.py) run in the CI lane:

- the twenty by name, and the twenty counted as the draft's boards plus the manifest's promoted ones;
- each draft board a photograph inside `my_example_pics/`, the bytes its SHA-256 pins, the size it
  records, one of the piece sets the draft names, and exactly the facts still pending;
- each promoted fixture held by the manifest under one of the twenty names, and `measurement-only`: a
  board the draft holds out as the measurement is refused if it is promoted with permission to train;
- no board twice, whether as a board, as a reserve, or as a fixture the manifest already measures, and no
  board in both records at once;
- every photograph in `my_example_pics/` accounted for — held out, held back with the reason written, or
  promoted — so a photograph cannot be silently nobody's, and a file that is not a readable photograph is
  refused rather than skipped;
- the owner's permission, when it is recorded, quoting the file it was written to word for word, and
  `measurement-only` — a permission to train the twenty is refused, because #65 holds them out;
- `still_awaited` the same list as the manifest's, because the owner owes one list of facts, not two;
- the annotation naming exactly the corpus's twelve classes (the test holds that list to the corpus's own
  `config.json`), with a finished annotation naming the file that holds the boxes.

One fact it cannot check, and the reason the draft is not the set: the owner's approval of each expected
FEN. The permission itself no longer waits on anyone — it is written down beside them, below.

### The owner's permission

Written down in [`permission.md`](permission.md), quoted word for word by the draft: the owner took these
photographs of their own board, they may be kept here and measured as the bar, the twenty held out are
never trained on, and training is permitted for one set only — the further forty photographs supplied if
the bar is missed (issue #65's last criterion). The copyright is the owner's; this is not a third party's
licence, and nothing else is covered by it.

The owner's instruction was that the line be written in their name and cited to issue #65, so the file
records that too: who supplied the photographs, how they reached the repository, the date, and that we
wrote the line at the owner's instruction and nothing beyond it. `training` is `measurement-only`, and the
check refuses a permission that says otherwise — the twenty are the measurement, and a permission to train
them is not the one #65 asks for.

### What the twenty cover, and what they do not

Two boards are the starting position — all thirty-two pieces, every one of the twelve classes on each —
and the rest run from three pieces to about twenty-nine, from directly above to steeply oblique, under
even light and hard side light. Two gaps are recorded in the draft's `coverage`:

- **The tall pieces are close in silhouette from above** in this wooden set: the reference photographs fix
  which is which, and a labeller works from them rather than from the shapes alone.
- **The six sparse endgames carry no knight**, so knights are measured on the fuller boards. No board is a
  Digital board either: a lichess screenshot is still awaited.

### Promotion: a board becomes a fixture

The permission is on file; the approval of each FEN is still the owner's to give. A board is promoted into
`manifest.json` once its FEN is labelled — the FEN and the boxes are ours to label, the outline is the
owner's to set — and [Adding a board](#adding-a-board)'s steps hold from there. Promotion is by name, so
the photograph may stay where the owner's handover put it or move with the rest of the set:

1. Record the permission in `provenance.permission`, in the owner's words from
   [`permission.md`](permission.md); `training` stays `measurement-only`, because #65 holds these twenty
   out as the measurement, not as training data. Only a miss of the owner's bar puts further permitted
   photographs into the training split.
2. Label the expected FEN; record who labelled it and when, and leave `label.approved_by_owner` false
   until the owner has checked. The twelve-class boxes do not wait on this: they are already derived and
   staged with the corpus's measurement split, which is the record that reads them.
3. Record the outline the owner sets with Adjust under `outline.corners` where the automatic fit is
   refused — on a pale carpet most of these boards will be.
4. Delete the board from `held-out.json` and add the manifest entry in the same change. The check counts
   the two records together — twenty boards between them — so a board cannot be in neither place, and a
   board left in both is refused by name.
5. Add the fixture's floor to `OWNER_MEASURED` in `RealBoardRecogniserTest` — its lowest measured row,
   less a square (ADR-0021) — and to `MEASURED` in `RealBoardRecogniserDeviceTest`, which holds the same
   numbers; run `./gradlew :app:testDebugUnitTest --tests 'com.chesssnap.recognition.*'` to read
   `app/build/recogniser/fixtures.md`.

A board may be promoted on its own, and the check holds while the two records add up. When the last board
moves, the draft has served its purpose: delete `held-out.json`, `held_out.py`, `tests/test_held_out.py`
and this tool's `.gitignore`, drop the two CI steps that run them, and let the manifest alone carry the
set. `annotation.state` is `done` and the boxes are staged, so that fact no longer retires anything.

Promotion is also what makes the twenty held out of the corpus's training splits: the builder reads this
manifest and drops every board that is not `permitted` with its written permission recorded, by its bytes.
Until they are promoted, the twenty are held out of the manifest, not out of the corpus.

The twenty-eight photographs are about 35 MB of the clone, and they are committed on purpose: a measurement
board is only traceable while its bytes are the bytes the record pins. They are stored as the owner's camera
produced them — no re-encode, no crop — so the boxes are drawn in the pixels the reader actually sees.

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
5. Add the fixture's floor to `OWNER_MEASURED` in `RealBoardRecogniserTest`: its own lowest row in the
   report, less a square, so a regression fails without ordinary classifier variation flaking the build.
   The row is a range rather than a number — the detector's scores move in the last place with the CPU's
   arithmetic, and a machine reads a square or two more or fewer (ADR-0021) — so the floor is the low end
   of what has been measured, and the pull-request lane is what measures it on a machine that is not
   yours.
6. Run `./gradlew :app:testDebugUnitTest --tests 'com.chesssnap.recognition.*'` and read
   `app/build/recogniser/fixtures.md`. The emulator's floors in `RealBoardRecogniserDeviceTest` are the
   same numbers, so add the fixture there too.
