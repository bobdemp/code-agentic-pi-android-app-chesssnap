# The fixture floors allow for the machine's arithmetic

The pull-request lane went red on the one commit that carries the whole-board detector (#68, run
50383177028), on a re-run, with one test failing: `every board reads to a Board Read, and the report
states every board's accuracy`. The checkout is the same bytes as the developer's, the weights are the
same pinned files, and the report the runner uploaded shows the same table read by a different machine:

| Board | Developer's machine | GitHub runner | Floor at the time |
|---|---|---|---|
| `01-top-view.jpg` | 50/18/32 | 48/16/32 | 49/17/32 — **below it** |
| `app-digital-board-starting-position.jpg` | 41/9/32 | 39/7/32 | 40/8/31 — **below it** |
| `06-fianchetto.jpg` | 54/23/31 | 55/24/31 | 53/22/30 |
| `03-perfil-view-6.jpg`, `04-perfil-view-8.jpg`, `05-perfil-view-9-e4.jpg`, `owner-board-01` | as the runner read them | — | above |

The read of a fixture is not the same on every machine. ADR-0016's convention — "each fixture's floor is
its own row less a square" — was written when the two classifiers it replaced used a threshold the scores
sat far from; the whole-board detector's scores do not.

## What the measurement says

- **The detector's scores move in the last place with the CPU's arithmetic.** The input tensor is the same
  bytes on every machine (`DetectorInput`), but OpenCV's and ONNX Runtime's kernels are selected per CPU
  instruction set, so sums over 512-wide rows do not accumulate in the same order. The graph is int8
  quantised, which magnifies a last-bit difference into a different quantisation bin.
- **A dozen of its queries score within a hundredth of the 0.55 floor on every fixture.** `01-top-view.jpg`
  has a white pawn at 0.5517 and a white bishop at 0.5699; `03-perfil-view-6.jpg` a white pawn at 0.5520;
  `04-perfil-view-8.jpg` a black bishop at 0.5654. A score that close to the floor is a coin toss between
  two machines — and a piece the detector stops naming is a square the read loses, and the piece with it.
- **Perturbing the detector's input tensor by 1e-6 — a hundred times smaller than any JPEG difference —
  reproduces the runner's numbers and goes past them.** Over ten draws per fixture: `01-top-view.jpg`
  48–50 squares, `03-perfil-view-6.jpg` 51–56, `04-perfil-view-8.jpg` 50–52, `05-perfil-view-9-e4.jpg`
  59–60, `06-fianchetto.jpg` 54–56, `app-digital-board-starting-position.jpg` 37–41, `owner-board-01`
  58–59, the two empty boards 64/64 on every draw.
- **The detector's queries permute; the read does not collapse.** The same piece is often named by a
  different query index from one draw to the next (a DETR decoder's queries are exchangeable), so a hundred
  detections change and the read still moves a square or two: the placement aggregation is what makes the
  read stable, not the scores.
- **Where both corner paths land on the same outline, they read identically on every draw.** The automatic
  and classical reads agree exactly on five of the six photographs and on both Digital boards, and on
  `03-perfil-view-6.jpg` they differ by 1–3 squares — the outline difference ADR-0019 records, moved a
  square by the arithmetic.

## The decision

**A floor is the fixture's lowest measured row, less a square — and the row is measured across machines,
not pinned to the one the floor was written on.** The floor stays a floor: a read that falls below it is a
regression, and one square of ordinary variation is still given away.

- **The lowest row is the one measured, not the one hoped for.** Each floor in `SPIKE_MEASURED`,
  `DIGITAL_MEASURED` and `OWNER_MEASURED` names beside it the three measures it comes from: this machine's
  row, the GitHub runner's row, and the low end of the perturbation draws. `01-top-view.jpg`'s floor is 47
  squares, 15 pieces, 32 empty squares; the drawn starting position's is 36, 4, 31.
- **This supersedes the "its own row less a square" wording of ADR-0016, ADR-0017, ADR-0018, ADR-0019 and
  ADR-0020.** Those decisions' gates stand exactly as they are — a floor per fixture, one square of slack,
  the empty boards perfect because there is no square on them to give away. What changed is which row the
  floor is computed from: the lowest one a machine has read, not the highest.
- **An empty board keeps its perfect floor, and it is measured to deserve it.** Both empty boards read
  64/64 on this machine, on the runner and under every perturbation draw, so there is nothing to give away
  there: a piece invented on an empty square still fails the build.
- **The corner promise's allowance is four squares on `03-perfil-view-6.jpg` rather than three.** The two
  paths read the same tensor, so their difference moves with the machine; under perturbation it ran 1–3,
  and the allowance is now the widest of those with a square of margin.
- **The device test holds the same floors.** `RealBoardRecogniserDeviceTest` already copies the JVM
  suite's floors so a phone is held to the read the app was measured at; a phone's arithmetic differs from
  a desktop's too, which is the same reason.

## Consequences

- **The gate is now three or four squares wide on two boards instead of one.** `01-top-view.jpg`'s floor
  moved from 49 to 47 and the drawn starting position's from 40 to 36. It still catches the regressions it
  exists for — a rank read empty, the pieces a classifier stops naming, a path that stops reading a board
  at all — which are whole squares of structure, and both of the regressions this gate has actually caught
  were larger than that. On the two boards that moved it is no longer a gate on a one-square change, and
  nothing else in the suite can be: the read itself moves that far between machines.
- **The report's rows are per-machine and always were.** `build/recogniser/fixtures.md` is what the machine
  that ran it read; two machines' reports differ by a square or two on the boards named above. A row quoted
  as a contract is the range, not one run's number.
- **A machine that reads below these floors will still fail the build.** That is deliberate: the floors are
  the low end of what has been measured, not a floor chosen to be unreachable. If a runner reads below them,
  the perturbation draws are re-measured and the finding recorded here is extended — with the number and the
  machine beside it, not a floor lowered until it stops being a gate.

## What this does not fix

- **The detector is that near its floor.** A dozen queries within a hundredth of 0.55 on every fixture is a
  property of this export, not of the build. Retuning the score floor, or exporting a graph that is not
  int8, would make the read less sensitive — and it would change every row in the table, so it is a change
  to the model and its measurement, not to this gate.
- **`01-top-view.jpg` and the drawn starting position are still below the owner's bar.** Their rows were
  already the report's worst two before this decision; the floor moving does not move the read.
- **Nothing here makes a read reproducible across machines.** The floors allow for the difference instead.
  Reproducibility would need the same arithmetic everywhere, which the CPU's own kernels do not give.

## The tests

- `RealBoardRecogniserTest`: the floors in `SPIKE_MEASURED`, `DIGITAL_MEASURED` and `OWNER_MEASURED` are
  the lowest measured rows less a square, each with its three measures named beside it, and the corner
  promise's allowance is four squares on `03-perfil-view-6.jpg`.
- `RealBoardRecogniserDeviceTest`: the emulator holds the same floors, so a phone is held to the same low
  end rather than to a row only a desktop reads.
