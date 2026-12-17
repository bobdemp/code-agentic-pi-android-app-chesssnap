"""Reading a photograph through a quad: the view the grid fitting reads (issue #65).

The fitting in `grid.py` asks a view for the grey level at a point of the playing surface's own
coordinates; this is the view that answers from the photograph itself. Pillow is the only thing
imported beyond the standard library, and only here — as in `tools/board-art`, it is a
generation-time tool, not something the app or the corpus build depends on.

The photograph is warped once per candidate quad into a square canvas with a margin around the
playing surface, so a square is a square whatever the perspective did to it: a board photographed at
45° has its far rank three pixels tall in the photograph and a hundred in the canvas, and the
fitting then reads both ranks the same way.
"""
from __future__ import annotations

from pathlib import Path

from PIL import Image, ImageDraw

from .grid import FILES, Quad, View, coefficients

#: Pixels per side of the warped canvas, and how far around the playing surface it reaches, in
#: board coordinates. Half of the margin is spent where a boundary search can look outside the
#: corners it was given; the rest is a square's worth of board beyond that.
SIZE = 640
MARGIN = 0.10

#: The overlay a person checks a fit from: smaller than the canvas the fitting reads, with a margin
#: of a square's worth of board around the playing surface.
OVERLAY_SIZE = 480
OVERLAY_MARGIN = 0.08


class PhotoView(View):
    """One photograph, warped through a candidate quad, read in the board's own coordinates."""

    def __init__(self, image: Image.Image, quad: Quad) -> None:
        self.size = SIZE
        self.margin = MARGIN
        self.pixels_per_board = SIZE / (1.0 + 2 * MARGIN)
        warped = image.transform((SIZE, SIZE), Image.PERSPECTIVE,
                                 perspective(image.size, quad, SIZE, MARGIN), Image.BILINEAR)
        self.pixels = warped.load()

    def luma(self, u: float, v: float) -> float:
        """Bilinear grey level at the playing surface's (u, v), clamped to the canvas."""
        x = (u + self.margin) * self.pixels_per_board - 0.5
        y = (v + self.margin) * self.pixels_per_board - 0.5
        limit = self.size - 1.001
        x = 0.0 if x < 0.0 else (limit if x > limit else x)
        y = 0.0 if y < 0.0 else (limit if y > limit else y)
        x0, y0 = int(x), int(y)
        tx, ty = x - x0, y - y0
        pixels = self.pixels
        r, g, b = pixels[x0, y0]
        top = (r + g + b) * (1.0 - tx)
        r, g, b = pixels[x0 + 1, y0]
        top += (r + g + b) * tx
        r, g, b = pixels[x0, y0 + 1]
        bottom = (r + g + b) * (1.0 - tx)
        r, g, b = pixels[x0 + 1, y0 + 1]
        bottom += (r + g + b) * tx
        return (top * (1.0 - ty) + bottom * ty) / 3.0


def perspective(size: tuple[int, int], quad: Quad, canvas: int, margin: float) -> list[float]:
    """Pillow's eight perspective coefficients for this quad, canvas pixel → photograph pixel.

    Pillow maps an output pixel (X, Y) to an input pixel through `(aX + bY + c)/(gX + hY + 1)` and
    the same in y; the quad's own homography maps the playing surface's (u, v) to photograph
    fractions, and canvas pixel (X, Y) is board coordinate `(X·scale − margin, Y·scale − margin)`.
    """
    a, b, c, d, e, f, g, h = coefficients(quad)
    width, height = size
    scale = (1.0 + 2 * margin) / canvas
    zero = 1.0 - margin * (g + h)
    return [a * scale * width / zero, b * scale * width / zero,
            (c - margin * (a + b)) * width / zero,
            d * scale * height / zero, e * scale * height / zero,
            (f - margin * (d + e)) * height / zero,
            g * scale / zero, h * scale / zero]


def render_overlay(image: Image.Image, quad: Quad, path: Path) -> None:
    """Write the photograph rectified through this quad, with the eight squares drawn on.

    The picture a person checks the fit from: on a corner that follows the squares, the grid lines
    land on the boundaries between light and dark, and the playing surface fills the red outline.
    """
    canvas, margin = OVERLAY_SIZE, OVERLAY_MARGIN
    flat = image.transform((canvas, canvas), Image.PERSPECTIVE,
                           perspective(image.size, quad, canvas, margin), Image.BILINEAR)
    painter = ImageDraw.Draw(flat)
    for line in range(FILES + 1):
        at = (margin + line / FILES) * canvas / (1.0 + 2 * margin)
        edge = line in (0, FILES)
        colour = (255, 0, 0) if edge else (0, 255, 255)
        painter.line([(at, 0), (at, canvas - 1)], fill=colour, width=2 if edge else 1)
        painter.line([(0, at), (canvas - 1, at)], fill=colour, width=2 if edge else 1)
    Path(path).parent.mkdir(parents=True, exist_ok=True)
    flat.save(path, quality=90)
