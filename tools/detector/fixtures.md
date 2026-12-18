# Recogniser accuracy on the fixture boards — the whole-board detector

Every board is scored the way the app reads it: the detector sees the decoded photo, each detection is placed on the square its box's base stands on, and a square's Confidence is the detection's score (an empty square's is 1.0). The columns are `AccuracyReport.kt`'s own, so these rows are comparable with the rows the two classifiers it replaces are measured by. The owner's bar below is reported, never asserted as a build gate.

Exported graph: `detector-small_int8.onnx`, SHA-256 `5bffbc81d60e122c404867bb12964ff4eac2127d9fc21f36ad262fcc97c7f6df`, score floor 0.55, calibrated on 20 held-out deployment-domain photographs.

**Calibration and measurement overlap.** The int8 activation ranges come from those 20 photographs, and 20 of the boards scored below are those photographs, so their rows are in-sample for the quantised graph. The 7 boards that are not are the ones the graph was never calibrated on.

| Board | Kind | Squares | Pieces | Empty | Unclear | Wrong squares | Exactly right | Read |
|---|---|---|---|---|---|---|---|---|
| 01-top-view.jpg | photograph | 49/64 (76.6%) | 17/32 (53.1%) | 32/32 (100.0%) | 0 | 15 | no | 205 ms |
| 02-perfil-view-5-empty.jpg | photograph | 64/64 (100.0%) | 0/0 (n/a) | 64/64 (100.0%) | 0 | 0 | yes | 168 ms |
| 03-perfil-view-6.jpg | photograph | 56/64 (87.5%) | 24/32 (75.0%) | 32/32 (100.0%) | 1 | 8 | no | 161 ms |
| 04-perfil-view-8.jpg | photograph | 51/64 (79.7%) | 19/32 (59.4%) | 32/32 (100.0%) | 0 | 13 | no | 157 ms |
| 05-perfil-view-9-e4.jpg | photograph | 60/64 (93.8%) | 28/32 (87.5%) | 32/32 (100.0%) | 1 | 4 | no | 158 ms |
| 06-fianchetto.jpg | photograph | 54/64 (84.4%) | 23/32 (71.9%) | 31/32 (96.9%) | 0 | 10 | no | 179 ms |
| owner-board-01 | photograph | 58/64 (90.6%) | 22/26 (84.6%) | 36/38 (94.7%) | 1 | 6 | no | 179 ms |
| owner-board-02 | photograph | 62/64 (96.9%) | 1/3 (33.3%) | 61/61 (100.0%) | 0 | 2 | no | 199 ms |
| owner-board-03 | photograph | 58/64 (90.6%) | 26/32 (81.2%) | 32/32 (100.0%) | 0 | 6 | no | 186 ms |
| owner-board-04 | photograph | 50/64 (78.1%) | 18/32 (56.2%) | 32/32 (100.0%) | 1 | 14 | no | 204 ms |
| owner-board-05 | photograph | 62/64 (96.9%) | 4/5 (80.0%) | 58/59 (98.3%) | 1 | 2 | no | 190 ms |
| owner-board-06 | photograph | 58/64 (90.6%) | 4/8 (50.0%) | 54/56 (96.4%) | 0 | 6 | no | 182 ms |
| owner-board-07 | photograph | 62/64 (96.9%) | 9/11 (81.8%) | 53/53 (100.0%) | 0 | 2 | no | 179 ms |
| owner-board-08 | photograph | 63/64 (98.4%) | 12/13 (92.3%) | 51/51 (100.0%) | 1 | 1 | no | 188 ms |
| owner-board-09 | photograph | 60/64 (93.8%) | 9/13 (69.2%) | 51/51 (100.0%) | 1 | 4 | no | 200 ms |
| owner-board-10 | photograph | 59/64 (92.2%) | 10/15 (66.7%) | 49/49 (100.0%) | 0 | 5 | no | 197 ms |
| owner-board-11 | photograph | 57/64 (89.1%) | 18/25 (72.0%) | 39/39 (100.0%) | 0 | 7 | no | 185 ms |
| owner-board-12 | photograph | 54/64 (84.4%) | 15/25 (60.0%) | 39/39 (100.0%) | 0 | 10 | no | 190 ms |
| owner-board-13 | photograph | 61/64 (95.3%) | 3/5 (60.0%) | 58/59 (98.3%) | 0 | 3 | no | 184 ms |
| owner-board-14 | photograph | 55/64 (85.9%) | 18/26 (69.2%) | 37/38 (97.4%) | 0 | 9 | no | 191 ms |
| owner-board-15 | photograph | 61/64 (95.3%) | 23/26 (88.5%) | 38/38 (100.0%) | 0 | 3 | no | 191 ms |
| owner-board-16 | photograph | 59/64 (92.2%) | 24/29 (82.8%) | 35/35 (100.0%) | 0 | 5 | no | 207 ms |
| owner-board-17 | photograph | 60/64 (93.8%) | 6/8 (75.0%) | 54/56 (96.4%) | 0 | 4 | no | 184 ms |
| owner-board-18 | photograph | 52/64 (81.2%) | 21/32 (65.6%) | 31/32 (96.9%) | 0 | 12 | no | 200 ms |
| owner-board-19 | photograph | 60/64 (93.8%) | 9/13 (69.2%) | 51/51 (100.0%) | 0 | 4 | no | 193 ms |
| owner-board-20 | photograph | 54/64 (84.4%) | 22/32 (68.8%) | 32/32 (100.0%) | 0 | 10 | no | 189 ms |
| owner-board-21 | photograph | 56/64 (87.5%) | 24/32 (75.0%) | 32/32 (100.0%) | 0 | 8 | no | 190 ms |

## Summary

| Kind | Boards | Squares | Pieces | Empty | Median read | Worst board |
|---|---|---|---|---|---|---|
| photograph | 27 | 1555/1728 (90.0%) | 409/571 (71.6%) | 1146/1157 (99.0%) | 189 ms | `01-top-view.jpg` (15 wrong) |
| all boards | 27 | 1555/1728 (90.0%) | 409/571 (71.6%) | 1146/1157 (99.0%) | 189 ms | `01-top-view.jpg` (15 wrong) |

**Worst board:** `01-top-view.jpg` — 15 wrong squares.

**The owner's bar:** at least 94% of squares right and no more than two wrong squares on any one board.
**Photographs:** 27 boards; 1555/1728 (90.0%) squares right; their worst board has 15 wrong squares — below the bar.
Reported, never a build gate.

## The owner's set

The owner's own boards, scored by the same rules in the same columns as every other fixture, on photographs the detector never trained on and whose score floor was never tuned on (the floor is tuned on the corpus's validation split).
Expected FENs: 21, labelled by us; approved by the owner: 0.
**Still awaited from the owner:** the owner's approval of every expected FEN we label for them; 2-3 screenshots from the lichess app, with the piece set the owner uses on lichess.

| Board | Kind | Squares | Pieces | Empty | Unclear | Wrong squares | Exactly right | Read |
|---|---|---|---|---|---|---|---|---|
| owner-board-01 | photograph | 58/64 (90.6%) | 22/26 (84.6%) | 36/38 (94.7%) | 1 | 6 | no | 179 ms |
| owner-board-02 | photograph | 62/64 (96.9%) | 1/3 (33.3%) | 61/61 (100.0%) | 0 | 2 | no | 199 ms |
| owner-board-03 | photograph | 58/64 (90.6%) | 26/32 (81.2%) | 32/32 (100.0%) | 0 | 6 | no | 186 ms |
| owner-board-04 | photograph | 50/64 (78.1%) | 18/32 (56.2%) | 32/32 (100.0%) | 1 | 14 | no | 204 ms |
| owner-board-05 | photograph | 62/64 (96.9%) | 4/5 (80.0%) | 58/59 (98.3%) | 1 | 2 | no | 190 ms |
| owner-board-06 | photograph | 58/64 (90.6%) | 4/8 (50.0%) | 54/56 (96.4%) | 0 | 6 | no | 182 ms |
| owner-board-07 | photograph | 62/64 (96.9%) | 9/11 (81.8%) | 53/53 (100.0%) | 0 | 2 | no | 179 ms |
| owner-board-08 | photograph | 63/64 (98.4%) | 12/13 (92.3%) | 51/51 (100.0%) | 1 | 1 | no | 188 ms |
| owner-board-09 | photograph | 60/64 (93.8%) | 9/13 (69.2%) | 51/51 (100.0%) | 1 | 4 | no | 200 ms |
| owner-board-10 | photograph | 59/64 (92.2%) | 10/15 (66.7%) | 49/49 (100.0%) | 0 | 5 | no | 197 ms |
| owner-board-11 | photograph | 57/64 (89.1%) | 18/25 (72.0%) | 39/39 (100.0%) | 0 | 7 | no | 185 ms |
| owner-board-12 | photograph | 54/64 (84.4%) | 15/25 (60.0%) | 39/39 (100.0%) | 0 | 10 | no | 190 ms |
| owner-board-13 | photograph | 61/64 (95.3%) | 3/5 (60.0%) | 58/59 (98.3%) | 0 | 3 | no | 184 ms |
| owner-board-14 | photograph | 55/64 (85.9%) | 18/26 (69.2%) | 37/38 (97.4%) | 0 | 9 | no | 191 ms |
| owner-board-15 | photograph | 61/64 (95.3%) | 23/26 (88.5%) | 38/38 (100.0%) | 0 | 3 | no | 191 ms |
| owner-board-16 | photograph | 59/64 (92.2%) | 24/29 (82.8%) | 35/35 (100.0%) | 0 | 5 | no | 207 ms |
| owner-board-17 | photograph | 60/64 (93.8%) | 6/8 (75.0%) | 54/56 (96.4%) | 0 | 4 | no | 184 ms |
| owner-board-18 | photograph | 52/64 (81.2%) | 21/32 (65.6%) | 31/32 (96.9%) | 0 | 12 | no | 200 ms |
| owner-board-19 | photograph | 60/64 (93.8%) | 9/13 (69.2%) | 51/51 (100.0%) | 0 | 4 | no | 193 ms |
| owner-board-20 | photograph | 54/64 (84.4%) | 22/32 (68.8%) | 32/32 (100.0%) | 0 | 10 | no | 189 ms |
| owner-board-21 | photograph | 56/64 (87.5%) | 24/32 (75.0%) | 32/32 (100.0%) | 0 | 8 | no | 190 ms |

**Worst board:** `owner-board-04` — 14 wrong squares.

**The owner's bar:** at least 94% of squares right and no more than two wrong squares on any one board.
**The owner's set:** 21 boards; 1221/1344 (90.8%) squares right; their worst board has 14 wrong squares — below the bar.
Reported, never a build gate.
