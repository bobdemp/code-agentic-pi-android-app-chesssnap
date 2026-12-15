#!/usr/bin/env python3
"""Cut the app's board and piece artwork out of the reference board (ADR-0014, ADR-0020).

The reference is the 784x781 board attached to issue #30 — a glossy blue-and-silver board with a
bevelled blue frame and twelve perspective pieces. The tiles come out as two square images (light and
dark) and White's six pieces come out as 82x82 sprites on a transparent canvas, positioned exactly
where they stood on the reference tile. Drawing those sprites back over those tiles reproduces the
reference board, and a Position that is not the initial one simply draws different pieces.

Black's six pieces are not cut from the reference at all: they are White's, with the light and the dark
ink swapped (issue #51). The reference drew Black as its own set of shapes, so Black's knight was not
White's knight, and the owner asked for one set of shapes drawn two ways.

Usage:
    python3 tools/board-art/generate_board_art.py --source /path/to/issue-30.png \
        --out app/src/main/res/drawable-nodpi

Without the reference to hand, Black's sprites alone can be rewritten from the White ones already
committed:

    python3 tools/board-art/generate_board_art.py --recolour \
        --out app/src/main/res/drawable-nodpi

Only Pillow is needed, and only at generation time: the app ships the PNGs, not the script.
"""

from __future__ import annotations

import argparse
import hashlib
from collections import deque
from pathlib import Path

from PIL import Image, ImageFilter

# The reference's grid. The board's outer frame is at 0..783; the first tile starts at (60, 59), and
# every tile is 82x82 with a two-pixel bevelled gap baked into the right and bottom edge.
CELL_X = 60
CELL_Y = 59
CELL = 82
REFERENCE_SIZE = (784, 781)
# The bytes the grid was measured against. A same-sized picture with a different board would cut the
# artwork in the wrong places, so the script pins the source the way the recogniser pins its weights.
REFERENCE_SHA256 = "589ebebbcf4c8b6c6cce21efd56d37352c3292c7000f99fb8a3c450f60ab27d6"

# A tile's own rounded rim lives within the first few pixels of the cell. Cropping this far in leaves
# only the tile's face and the piece, and no rim, in the sprite. Six is the deepest inset that keeps
# the white knight's outline whole: seven cuts through its head.
INSET = 6

# The flood fill that finds a piece walks the smooth tile face and stops at the edge of the piece.
# This is the luminance gradient that counts as an edge; the tile's gloss is softer than this.
EDGE_GRADIENT = 20

# The bottom of the crop is where a tile's bevelled rim can still touch a standing piece's shadow.
# Below this row, any blue pixel belongs to the rim rather than to a piece: pieces are achromatic.
BOTTOM_BAND = 56
BLUE_EXCESS = 10

# One representative square for every piece White has, as (column, row) on the reference. White's
# pieces come from the bottom two ranks, exactly as the reference arranges them.
WHITE_PIECES = {
    "piece_white_king": (4, 7),
    "piece_white_queen": (3, 7),
    "piece_white_rook": (0, 7),
    "piece_white_bishop": (2, 7),
    "piece_white_knight": (1, 7),
    "piece_white_pawn": (0, 6),
}

# Black's piece of each kind is White's, recoloured: the reference's own Black pieces are a different
# set of shapes, and one set drawn two ways is what the owner asked for (issue #51).
BLACK_PIECES = {
    "piece_black_king": "piece_white_king",
    "piece_black_queen": "piece_white_queen",
    "piece_black_rook": "piece_white_rook",
    "piece_black_bishop": "piece_white_bishop",
    "piece_black_knight": "piece_white_knight",
    "piece_black_pawn": "piece_white_pawn",
}

# An empty square of each colour, taken from a rank that holds no pieces in the reference. The
# checkerboard alternates from the first tile, so (0, 3) is dark and (1, 3) is light.
LIGHT_TILE = (1, 3)
DARK_TILE = (0, 3)


def cell(reference: Image.Image, column: int, row: int) -> Image.Image:
    """The 82x82 cell at [column], [row] of the reference's grid."""
    left = CELL_X + column * CELL
    top = CELL_Y + row * CELL
    return reference.crop((left, top, left + CELL, top + CELL))


def luminance(pixel: tuple[int, int, int]) -> int:
    red, green, blue = pixel
    return (red * 299 + green * 587 + blue * 114) // 1000


def piece_sprite(reference: Image.Image, column: int, row: int) -> Image.Image:
    """The piece on the reference square at [column], [row], on a transparent 82x82 canvas.

    The piece is what the tile's own face cannot reach: flood fill the smooth tile from the crop's
    border, stopping at the luminance gradient the piece's outline makes, and whatever was not
    reached is the piece. The fill then loses the tile's bottom rim (which can touch a piece's
    shadow), is eroded by a pixel to drop the tile colour caught on its edge, and is feathered so the
    sprite is not a staircase when the board is small.
    """
    tile = cell(reference, column, row)
    inner = tile.crop((INSET, INSET, CELL - INSET, CELL - INSET))
    width, height = inner.size
    pixels = inner.load()

    levels = [[luminance(pixels[x, y]) for x in range(width)] for y in range(height)]
    gradient = [[0] * width for _ in range(height)]
    for y in range(height):
        for x in range(width):
            left = max(0, x - 1)
            right = min(width - 1, x + 1)
            above = max(0, y - 1)
            below = min(height - 1, y + 1)
            dx = levels[y][right] - levels[y][left]
            dy = levels[below][x] - levels[above][x]
            gradient[y][x] = (dx * dx + dy * dy) ** 0.5

    barrier = [[gradient[y][x] > EDGE_GRADIENT for x in range(width)] for y in range(height)]
    background = [[False] * width for _ in range(height)]
    queue: deque[tuple[int, int]] = deque()
    for x in range(width):
        for y in (0, height - 1):
            if not barrier[y][x] and not background[y][x]:
                background[y][x] = True
                queue.append((x, y))
    for y in range(height):
        for x in (0, width - 1):
            if not barrier[y][x] and not background[y][x]:
                background[y][x] = True
                queue.append((x, y))
    while queue:
        x, y = queue.popleft()
        for nx, ny in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
            if 0 <= nx < width and 0 <= ny < height and not background[ny][nx] and not barrier[ny][nx]:
                background[ny][nx] = True
                queue.append((nx, ny))

    foreground = [[0 if background[y][x] else 255 for x in range(width)] for y in range(height)]
    seen = [[False] * width for _ in range(height)]
    components: list[list[tuple[int, int]]] = []
    for y in range(height):
        for x in range(width):
            if foreground[y][x] and not seen[y][x]:
                component: list[tuple[int, int]] = []
                pending: deque[tuple[int, int]] = deque([(x, y)])
                seen[y][x] = True
                while pending:
                    cx, cy = pending.popleft()
                    component.append((cx, cy))
                    for nx, ny in ((cx + 1, cy), (cx - 1, cy), (cx, cy + 1), (cx, cy - 1)):
                        if 0 <= nx < width and 0 <= ny < height and foreground[ny][nx] and not seen[ny][nx]:
                            seen[ny][nx] = True
                            pending.append((nx, ny))
                components.append(component)

    # Everything but the largest component is the tile's gloss or rim: the piece is what a whole
    # outline encloses.
    piece = max(components, key=len)
    alpha = Image.new("L", (width, height), 0)
    alpha_pixels = alpha.load()
    for x, y in piece:
        alpha_pixels[x, y] = 255

    for y in range(BOTTOM_BAND, height):
        for x in range(width):
            if alpha_pixels[x, y]:
                red, _green, blue = pixels[x, y]
                if blue - red > BLUE_EXCESS:
                    alpha_pixels[x, y] = 0

    alpha = alpha.filter(ImageFilter.MinFilter(3)).filter(ImageFilter.GaussianBlur(0.8))

    sprite = inner.convert("RGBA")
    sprite_pixels = sprite.load()
    alpha_pixels = alpha.load()
    for y in range(height):
        for x in range(width):
            value = alpha_pixels[x, y]
            if value < 250:
                # The set's pieces all have a dark outline, so a semi-transparent edge is the outline
                # fading out rather than a sliver of the tile it was cut from.
                sprite_pixels[x, y] = (8, 8, 8, value)
    sprite.putalpha(alpha)

    canvas = Image.new("RGBA", (CELL, CELL), (0, 0, 0, 0))
    canvas.paste(sprite, (INSET, INSET), sprite)
    return canvas


def recoloured(sprite: Image.Image) -> Image.Image:
    """[sprite] inked the other way round, with its silhouette kept exactly.

    White's pieces are light bodies inside a dark outline, so inverting every colour channel turns one
    into the dark body inside a light outline the board's Black pieces wear. The alpha channel is left
    alone, which is what makes the two colours one set of shapes rather than two (issue #51).
    """
    red, green, blue, alpha = sprite.convert("RGBA").split()
    swapped = [channel.point(lambda value: 255 - value) for channel in (red, green, blue)]
    return Image.merge("RGBA", (*swapped, alpha))


def reference_of(source: Path, parser: argparse.ArgumentParser) -> Image.Image:
    """[source] as the reference picture, refusing one the grid above was not measured for."""
    digest = hashlib.sha256(source.read_bytes()).hexdigest()
    if digest != REFERENCE_SHA256:
        parser.error(
            f"{source} has SHA-256 {digest}; the grid below is measured for the "
            f"{REFERENCE_SIZE[0]}x{REFERENCE_SIZE[1]} attachment on issue #30, whose SHA-256 is "
            f"{REFERENCE_SHA256}",
        )

    reference = Image.open(source).convert("RGB")
    if reference.size != REFERENCE_SIZE:
        parser.error(
            f"{source} is {reference.size[0]}x{reference.size[1]}; the grid below is measured "
            f"for the {REFERENCE_SIZE[0]}x{REFERENCE_SIZE[1]} attachment on issue #30",
        )
    return reference


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, help="the 784x781 issue #30 reference")
    parser.add_argument("--out", type=Path, required=True, help="the drawable-nodpi directory to write")
    parser.add_argument(
        "--recolour",
        action="store_true",
        help="write only Black's pieces, from the White sprites already in --out, and read no reference",
    )
    args = parser.parse_args()

    if args.recolour and args.source is not None:
        parser.error("--recolour derives Black's pieces from White's, so it takes no --source")
    if not args.recolour and args.source is None:
        parser.error(
            "give --source to cut the artwork out of the issue #30 reference, or --recolour to rewrite "
            "Black's pieces from the White ones already in --out",
        )

    args.out.mkdir(parents=True, exist_ok=True)

    if args.recolour:
        missing = [name for name in WHITE_PIECES if not (args.out / f"{name}.png").is_file()]
        if missing:
            parser.error(
                f"--recolour derives Black's pieces from White's, and {args.out} holds no "
                f"{', '.join(f'{name}.png' for name in missing)}",
            )
        white = {name: Image.open(args.out / f"{name}.png").convert("RGBA") for name in WHITE_PIECES}
        described = f"{len(BLACK_PIECES)} recoloured pieces"
    else:
        reference = reference_of(args.source, parser)
        cell(reference, *LIGHT_TILE).save(args.out / "board_tile_light.png")
        cell(reference, *DARK_TILE).save(args.out / "board_tile_dark.png")
        white = {name: piece_sprite(reference, column, row) for name, (column, row) in WHITE_PIECES.items()}
        for name, sprite in white.items():
            sprite.save(args.out / f"{name}.png")
        described = f"2 tiles and {len(WHITE_PIECES) + len(BLACK_PIECES)} pieces"

    for name, white_name in BLACK_PIECES.items():
        recoloured(white[white_name]).save(args.out / f"{name}.png")

    print(f"wrote {described} to {args.out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
