# The detector's training corpus

One twelve-class object-detection corpus, built from two licence-clean public sources, ready for the
detector's training recipe (issue #66). The photographs are gigabytes of third-party images, so they
are **staged outside the repository**: what is committed here is this tooling,
[`config.json`](config.json) and this record. Run the builder and it rebuilds the corpus from scratch.

The corpus is what the whole-board detector
([#62](https://github.com/bobdemp/code-agentic-pi-android-app-chesssnap/issues/62)) is fine-tuned
on — "detector" is the word #62 and its tickets use, and #69 brings the glossary's entry into line
with it. The corpus holds exactly the twelve piece classes, its splits are grouped by board so no
board is on both a training and a measurement side, and the boards this project measures itself are
kept out. The augmentation the recipe applies is config, here, beside the classes.

## The two sources

| | acapitani: chess-piece detection | Roboflow 100: chess-pieces |
|---|---|---|
| Licence | **MIT** | **CC BY 4.0** |
| Where | `acapitani/chesspiece-detection-yolo` on Hugging Face | `roboflow-100/chess-pieces-mjzgj`, version 2, COCO export |
| What it is | ~2,208 annotated photographs, twelve piece classes, YOLO labels | 289 real photographs of one board from one tripod angle, twelve piece classes plus a generic `bishop` and an unused `chess-pieces` class |
| How it arrives | downloaded from Hugging Face, pinned by SHA-256 | **the owner's hand-off** — an API key or a dropped archive |
| Role | training | training |

The acapitani dataset's own class list orders White's pawn, rook, knight, bishop, queen, king then
Black's, with a thirteenth "empty square" class it never annotates. The config maps each of those
indices to one of the twelve, and the thirteenth to nothing.

**We take the sources' published licences at their word.** Their cards and pages state MIT and
CC BY 4.0, both are inside the licence envelope ([ADR-0015](../../app/docs/adr/0015-cc-by-training-data-and-training-our-own-models.md)),
and that is the whole of the audit here: there is no provenance manifest and no licence checker.
No AGPL or Ultralytics-derived data and nothing non-commercial is in either source. When a weight
trained on this corpus ships, the Licence notice names both datasets and carries the CC BY 4.0
attribution, exactly as it does for the weights that ship today.

## The hand-off: the Roboflow archive

The Roboflow set is behind the owner's API key, and the Roboflow **site** refuses this environment
while its **API** does not. So there are two ways to supply it, and the builder says which it needs
rather than failing obscurely or building from a partial source:

```sh
# Either: let the builder ask the API for the version's COCO export and download it
export ROBOFLOW_API_KEY=...
python3 tools/detector-corpus/build_corpus.py

# Or: save the COCO export yourself and drop it where the builder looks
#     <staging>/downloads/roboflow-chess-pieces-mjzgj-coco.zip
#     (or pass --roboflow-archive <file>)
```

With no key and no archive the builder exits **2**, prints the path it looked at, and names both
routes. It decides that **before it downloads the other archive**, so a hand-off that cannot happen
costs nothing; it writes nothing either — no partial corpus, and an earlier corpus is left untouched.

The signed link the API returns is treated as a secret: it is never echoed in an error message, and
neither is the key. A version whose export Roboflow is still preparing is reported as such rather
than saved as an empty file.

The acapitani archive is public, so the builder downloads it (5 GB, SHA-256 `3b9f282f…73bc6` as
`config.json` pins it). A file that does not match the pin is refused by name. `--acapitani-archive`
supplies it by hand where the network is not available.

## The twelve classes, and a bishop with no colour

The classes, in the order the COCO `categories` use them (category id 0…11, as a Roboflow
export numbers them):

`white-pawn`, `white-knight`, `white-bishop`, `white-rook`, `white-queen`, `white-king`,
`black-pawn`, `black-knight`, `black-bishop`, `black-rook`, `black-queen`, `black-king`

The acapitani set names all twelve. The Roboflow set annotates a plain **`bishop`**: a piece whose
colour its labels do not record. Its colour is taken from the other pieces the same photograph was
labelled with:

- all of them one colour → the bishop is that colour, and the box is remapped;
- both colours on the photograph, or nothing else on it → the colour is not unambiguous, and **the
  whole photograph is excluded** — not just the box, because an unlabelled piece left in a training
  image teaches the detector a false negative.

In the published export that is one photograph; the other 288 are kept. A source class the config
does not name is refused with the class and the source in the message, because a silently dropped
class is a corpus that is quietly wrong. Only the classes the config maps to `null` — the unused
`chess-pieces` region and acapitani's "empty square" — are dropped, and their counts are recorded.

## Splits, grouped by board

Every photograph belongs to a **group**, and the group decides the split, so no board can appear in
both a training and a validation split:

| Source | Grouped by | Why |
|---|---|---|
| acapitani | the leading token of the file name (`G033_IMG003.jpg` → `G033`, `c691c519-alto_22.jpg` → `c691c519`) | its files are named in sessions, and a session is one board under one set-up |
| Roboflow | the source itself | the whole set is one board from one tripod angle, so it cannot be split across sides without leaking the board |
| any source | `photo`: one group per photograph | the rule for a source whose names say nothing about sessions; `config.json` chooses per source |

The sources' own `train`/`val` directories are ignored: the split is ours. It is a stable hash of the
config's `splits.seed` and the group, so a rebuild puts the same board in the same split, and a new
board does not move the boards already assigned. `splits.valid_fraction` is 0.15. The validation
split is what tunes the detector's confidence threshold; the acceptance measure stays the fixture
report. A build that would leave either split empty is refused.

Because the Roboflow set is one board, it lands wholly in one split — with the committed seed, in
training. Validation comes from acapitani's boards.

## The augmentation is config

`config.json`'s `augmentation` is the record the training recipe reads; it is copied into the
corpus's `corpus.json` so the data and the recipe agree by construction. It covers all seven the
spec asks for, as Albumentations transforms:

| Key | Transform | Range (probability 0.2–0.5) |
|---|---|---|
| `light` | `RandomBrightnessContrast` | brightness ±0.25 |
| `contrast` | `RandomBrightnessContrast` | contrast ±0.25 |
| `shadow` | `RandomShadow` | one or two shadows over the lower half |
| `blur` | `GaussianBlur` | kernel 3–7 |
| `jpeg` | `ImageCompression` | JPEG quality 35–95 |
| `perspective` | `Perspective` | scale 0.02–0.08 |
| `scale` | `RandomScale` | ±0.2 |

The config refuses to load without all seven, and each must name its transform and a probability, so
a typo fails the build instead of silently training without, say, shadows.

## The measurement boards stay out

The six CC0 fixture photographs and the owner's board are measured and never trained on
([ADR-0018](../../app/docs/adr/0018-the-owners-own-boards-are-a-traceable-fixture-set.md)). They are
excluded by their **bytes**, not their names: the builder reads the two records the repository
already keeps — `tools/recogniser-spike/manifest.json` and `tools/owner-fixtures/manifest.json` —
and takes every fixture that is not `permitted` with its written permission recorded. The spike's six
have no provenance at all, so they are measurement-only; the owner's board records
`measurement-only`. An owner board with written permission recorded may train, and the builder does
not invent a third rule.

A source photograph identical to a measurement board is copied, hashed, and then dropped, and the
exclusion is recorded. The same check drops a photograph that appears in both sources, so a repeated
image cannot sit on both sides of the split either. `corpus.json` lists both kinds of exclusion by
name, so a corpus that is short is short on the record.

## What a build writes

```
<staging>/
  downloads/                    the two archives, as downloaded or dropped
  corpus/
    train/
      _annotations.coco.json    COCO detect: the twelve categories, boxes in pixels
      <image files>             prefixed with their source id, copied byte for byte
    valid/
      _annotations.coco.json
      <image files>
    measurement/
      _annotations.coco.json    the owner's twenty and their boxes (issue #65)
      owner-board-NN.jpg        each held-out photograph, copied byte for byte
    corpus.json                 what was built, from which archives, what was kept out
```

`<staging>` defaults to `build/detector-corpus/`, which git ignores; nothing under it is ever
committed. `--staging` and `--out` put it elsewhere (another disk is a reasonable choice: the
archives and the corpus are about 10 GB together).

The images are never re-encoded and nothing is decoded: both label formats are relative to the stored
pixels, so the builder reads an image's size from its header and copies its bytes. The layout is the
one a Roboflow COCO export uses, which is what the detector's training code reads.

## What this build produced

From the published archives, on 2026-12-16:

| | Photographs | Boxes |
|---|---|---|
| `train` | 2,178 | 43,677 |
| `valid` | 318 | 6,219 |
| **corpus** | **2,496** | **49,896** |

That is 2,208 acapitani photographs and 288 of the Roboflow set's 289, in 151 boards — 150 acapitani
sessions and the Roboflow board — and no board is on both sides. The one Roboflow photograph left out
is the one whose bishop had no colour. Every class is in both splits, and neither source held a
measurement board, which is the outcome the exclusion is a guard against rather than a subtraction
from: the numbers would fall, and be recorded, if one ever did.

## Run it

Python 3.12 and the standard library for the build, its tests and the annotation — there is nothing
to install. Fitting a grid reads a photograph, so those two tools need Pillow, as the board art does:
it is a generation-time tool, not something the corpus build imports.

```sh
# The staging area and the corpus (5 GB download on the first run)
python3 tools/detector-corpus/build_corpus.py

# The annotation from the readings, and the check that the committed one is what they make
python3 tools/detector-corpus/annotate_held_out.py
python3 tools/detector-corpus/annotate_held_out.py --check

# Fit the twenty grids to their boards' own square lines, and check the committed ones
python3 tools/detector-corpus/fit_held_out.py --overlay build/held-out-overlays
python3 tools/detector-corpus/fit_held_out.py --check

# The tooling's tests: no network, no gigabytes, a few seconds (Pillow reads three photographs,
# and the rest of the tests skip that one when it is not installed)
python3 -m unittest discover -s tools/detector-corpus/tests
```

The builder prints where the corpus is, how many photographs and boxes each split holds, and how
many source photographs it kept out as measurement boards. Exit 0 is a corpus; exit 2 is the
Roboflow hand-off; exit 1 is any other refusal, and it says why.

## The measurement split: the owner's own boards (#65)

The corpus carries a third split that is never trained on and never tuned on: the owner's twenty
photographs of their own board, staged with the twelve-class boxes drawn for them. It is the number
the owner is quoted — the detector is judged on photographs it has never seen, from the domain it is
for.

The config names the two records it is staged from:

```json
"held_out": {
  "record": "tools/owner-fixtures/held-out.json",
  "annotation": "tools/detector-corpus/held-out-annotations.json"
}
```

The **record** is the fixture set's own: the twenty by name, each pinned by its bytes and size, the
reserve beside them, and where the owner's written permission is. The **annotation** is a COCO file
keyed by those same file names: the twelve categories in the corpus's order, one image per board, and
a box in pixels for every piece on it. A build refuses when the two disagree — a board with no boxes,
a box for a board the record does not hold out, an annotation in other classes, a box outside the
photograph, an image of another size than the record pins, a photograph that is not the bytes the
record pinned, or a permission that permits training.

The twenty are excluded from `train/` and `valid/` **by their bytes**, and so is the reserve: the
record is read before the sources are planned, so a public photograph of one of those boards is
copied, hashed, dropped and named in `corpus.json` like any other measurement board. That exclusion
does not wait on a board being promoted into the fixture manifest.

## The boxes: a square, through corners that follow the squares

The boxes are derived, not drawn. [`held-out-readings.json`](held-out-readings.json) is what a person
read off each of the twenty: the piece on every square that holds one. `annotate_held_out.py` maps
each occupied square's own four corners through the playing surface's four corners, and a box is the
upright rectangle those four corners sit in — all four, not the two on the diagonal, because on a
photograph taken at an angle a square is a quadrilateral and its diagonal's rectangle cuts the
corners off, a quarter of the square on the steepest board. So a box says *which square holds which
piece* — the question the owner's bar asks — and reading one photograph twice gives the same boxes.
`held-out-annotations.json` is what that makes: twenty photographs, 385 boxes, the twelve categories
in the corpus's order.

**The corners are fitted, not hand-read.** The Recogniser's outline is the starting point and not
the answer: on a board photographed at an angle it returns an axis-aligned rectangle where the
playing surface is a trapezoid, and on this folding board it also rides inside the printed border,
so a box could sit half a cell from the piece it names. [`grid.py`](detector_corpus/grid.py) refines
the four corners against the board's own checkerboard: the fourteen internal boundaries are scored
by the rule a square boundary obeys — crossing it goes from dark to light or back, which the
boundary's index fixes — so a printed border, a piece's edge or the fold seam reads *worse*; the
intersections of the boundaries found are a lattice, a reweighted least-squares homography through
it is the correction, and a correction is kept only when the photograph then reads more like a
checkerboard than the corners it replaced. A boundary the photograph cannot settle, because a rank
of pieces covers it, is dropped rather than allowed to drag the corners.

`fit_held_out.py` runs that over the twenty. Nineteen start from the Recogniser's outline; the
twentieth is the steepest photograph, where that outline was more than half a square out and the
fit had nothing to hold on to, so its corners were read off the photograph and recorded as that
board's `seed`. The readings keep the outline, the seed and the grid, so the boxes are reproducible
from the record, and each board carries the fit's own evidence: the checkerboard correlation of its
grid, the correlation of what it replaced, and the furthest any boundary the photograph can settle
now sits from it — under an eighth of a square on all twenty. `fit_held_out.py --check` is the
promise: started from the committed corners, the fitting settles on them and asks for no
correction. Every grid was also rendered rectified with its squares drawn on (`--overlay`) and read
against the board by eye.

One reading was corrected while the boxes were made: on `owner-board-20` the position had three black
rooks and no queen, which no game reaches, and the piece on d8 reads as the queen off the photograph
against the piece set's own reference photographs. The line in `held-out-positions.txt` says so, and
the owner's approval of the positions is still awaited.

## What this does not do

- It does not train. The recipe, the GPU runbook and the evaluation are
  [`tools/detector`](../detector/README.md) (issue #66); the run is #67.
- It does not read the positions. The annotation is derived from
  [`held-out-readings.json`](held-out-readings.json) — per board, the playing surface's four corners
  and the piece on every square that holds one — by `annotate_held_out.py`, so a box is the square a
  piece stands on and the same photograph read twice gives the same boxes. Reading the twenty is a
  person's work, done once; a build stages what that reading produced and refuses without it.
- It does not measure accuracy, tune the threshold or ship a weight.
  [`tools/detector`](../detector/README.md) tunes the threshold on this corpus's validation split and
  replays the exported ONNX file through the fixture report in the same columns as today's
  classifiers (#66, #68).
- It does not audit provenance. The sources' published licences are taken at their word, and the
  Licence notice names them when the weight ships.
