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
| `piece_*.png`           | each of the twelve pieces on a transparent 82×82 canvas                 |

The sprite and the tile are the same 82×82 cell as the reference, so a piece drawn over a tile lands
exactly where the reference placed it.

## Regenerating

Download the image attached to issue #30, then:

```sh
python3 tools/board-art/generate_board_art.py --source /path/to/issue-30.png \
    --out app/src/main/res/drawable-nodpi
```

Pillow is the only requirement, and only at generation time. The script pins the source by size and
SHA-256
(`589ebebbcf4c8b6c6cce21efd56d37352c3292c7000f99fb8a3c450f60ab27d6`), rather than silently cutting
the artwork in the wrong places when it is handed a different picture.
