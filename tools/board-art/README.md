# Board artwork

The board and pieces the app draws come from the reference image attached to
[issue #30](https://github.com/bobdemp/code-agentic-pi-android-app-chesssnap/issues/30): a 784×781
glossy blue-and-silver board with a bevelled frame and twelve pieces arranged in the initial
position. [ADR-0014](../../app/docs/adr/0014-the-board-wears-the-owners-artwork.md) records why the
app uses it.

`generate_board_art.py` cuts the artwork into the files the app ships, and nothing else: the app does
not read the reference at runtime, and neither the reference nor this script is in the APK.

## What it writes

Into `app/src/main/res/drawable-nodpi/`:

| File                   | What it is                                                            |
| ---------------------- | --------------------------------------------------------------------- |
| `board_tile_light.png` | one light square, rim and gap included, 82×82                         |
| `board_tile_dark.png`  | one dark square, the same                                               |
| `piece_white_*.png`    | each of White's six pieces, cut from the reference                      |
| `piece_black_*.png`    | the same six shapes with the light and the dark ink swapped             |

The sprite and the tile are the same 82×82 cell as the reference, so a piece drawn over a tile lands
exactly where the reference placed it.

**Black's sprites are not cut from the reference's Black pieces.** The reference draws Black as its own
set of shapes, so its Black rook is not its White rook; the owner asked for one set of shapes drawn two
ways (issue #51, [ADR-0020](../../app/docs/adr/0020-the-pieces-are-one-set-of-shapes-inked-twice.md)).
Each of Black's is White's sprite with every colour channel inverted and the alpha channel kept, so the
two colours differ in ink and never in shape.

## Regenerating

Download the image attached to issue #30, then:

```sh
python3 tools/board-art/generate_board_art.py --source /path/to/issue-30.png \
    --out app/src/main/res/drawable-nodpi
```

Without the reference to hand, Black's six can be rewritten from the White sprites already committed —
this reads no picture and touches no tile:

```sh
python3 tools/board-art/generate_board_art.py --recolour \
    --out app/src/main/res/drawable-nodpi
```

Black's six files change with either command, so `tools/owner-fixtures/manifest.json` has to pin them
again afterwards: `OwnerFixturesTest` fails until it does, which is how a hand-edited sprite is caught
too.

Pillow is the only requirement, and only at generation time. The script pins the source by size and
SHA-256
(`589ebebbcf4c8b6c6cce21efd56d37352c3292c7000f99fb8a3c450f60ab27d6`), rather than silently cutting
the artwork in the wrong places when it is handed a different picture.
