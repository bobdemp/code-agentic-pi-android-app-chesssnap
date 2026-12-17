"""The playing surface's grid, fitted to the board's own square lines (issue #65).

The Recogniser's outline is a good start and a poor finish: on a board photographed at an angle it
returns an axis-aligned rectangle where the playing surface is a trapezoid, and on this folding
board it also rides inside the printed border, so a square's box can sit half a cell from the piece
it names. The annotation's whole claim is *which square holds which piece*, so the corners have to
follow the squares rather than the surround.

This module refines four corners against the board's own checkerboard, and nothing else:

- the photograph is read through a *view*, which answers the grey level at a point of the playing
  surface's own coordinates `(u, v)` — `u` across the files, `v` down the ranks, both 0…1 for the
  playing surface ([`photos.PhotoView`](photos.py) is the photograph-backed one; the tests bring an
  analytic one);
- the fourteen internal boundaries are straight lines in that frame, and each is scored by the
  checkerboard's own rule: crossing a boundary must go from a dark square to a light one or back,
  which the boundary's index fixes. A line that sits on the printed border, a piece's edge or the
  fold seam reads *worse*, because none of those separate light from dark in the order a boundary
  must;
- the boundaries found give the intersections of the 8×8 lattice, and a least-squares homography
  through them (reweighted, because a rank of pieces hides its boundary) is the correction;
- the correction is kept only when it reads more like a checkerboard than the corners it replaced.

The corners the reading's boxes are made from are the *fitted* ones; what the Recogniser returned is
kept beside them in `held-out-readings.json` as the prior, and one board — the steepest, where the
Recogniser's rectangle was more than a half-cell out and the fit had nothing to hold on to — names
the seed a person read off the photograph.

Standard library only: a view is a `luma(u, v)` sampler, so the fitting itself never decodes a
photograph and the tests exercise it on a checkerboard they can compute.
"""
from __future__ import annotations

import math
from dataclasses import dataclass
from typing import Callable, Iterable, Mapping, Sequence

from .errors import CorpusError

#: A corner of the playing surface, as fractions of the photograph: 0…1 across and down.
Point = tuple[float, float]

#: The four corners, in the order the lattice runs: top-left (a8), top-right (h8), bottom-right
#: (h1), bottom-left (a1).
Quad = tuple[Point, Point, Point, Point]

CORNERS = ("tl", "tr", "br", "bl")

#: The eight files and eight ranks, and the fourteen boundaries between them.
FILES = 8
RANKS = 8
BOUNDARIES = tuple(range(1, FILES))

#: Where in a square the checkerboard template reads, in the square's own unit coordinates. Inside
#: the square's border ring and clear of its middle, where a piece stands.
OFFSETS = tuple((a, b) for a in (0.12, 0.37, 0.63, 0.88) for b in (0.12, 0.37, 0.63, 0.88))

#: How far either side of a boundary its edge is read, in squares.
REACH = 0.08

#: How far from where the candidate corners put it a boundary is looked for, and how far it may
#: tilt across the board: both in squares. A half-cell error is the usual failure, and a photograph
#: taken at a steep angle tilts a boundary by a couple of squares across the whole board.
OFFSET_RANGE = 0.40
TILT_RANGE = 2.4

#: A boundary whose best score is below this share of the median is one the photographs cannot
#: settle — a rank covered by pieces, or glare — and is left out of the correction rather than
#: dragging the corners somewhere the checkerboard does not put them.
WEAK_BOUNDARY = 0.6

#: Sixteen steps across the offset range and twelve across the tilt range, then three rounds of
#: refining the best cell, is enough to find a boundary and settles it to a hundredth of a square.
HUNT_GRID = (14, 12)
HUNT_REFINEMENTS = 3

#: A fitting that cannot hold at least this many boundaries in each direction is not a grid fit.
FEWEST_BOUNDARIES = 4


class CornerError(CorpusError):
    """The corners given are not four points that bound a playing surface."""


class View:
    """What the fitting reads: the grey level of the photograph at a point of the playing surface.

    `u` runs across the files from a to h, `v` down the ranks from 8 to 1, both 0…1 on the playing
    surface and beyond it where the search looks outside the corners it was given.
    """

    def luma(self, u: float, v: float) -> float:
        raise NotImplementedError


@dataclass(frozen=True)
class Fit:
    """What a fitting found: the corners, and the evidence that they follow the squares.

    `correlation` is how strongly the photograph reads as the checkerboard its coordinates say it
    is, -1…1; `before` is the same for the corners the fitting started from; `boundaries` is, per
    boundary the photograph can settle, how far (in squares) the corners leave it from where the
    squares put it.
    """

    quad: Quad
    correlation: float
    before: float
    boundaries: Mapping[tuple[bool, int], float]

    @property
    def worst_boundary(self) -> float:
        """The furthest a boundary the photograph settles sits from where the corners put it."""
        return max(self.boundaries.values(), default=0.0)


def coefficients(quad: Sequence[Point]) -> tuple[float, ...]:
    """The homography taking the playing surface's (u, v) to the photograph's fractions.

    `x = (a u + b v + c) / (g u + h v + 1)`, and the same in y with `d, e, f`. A homography and not
    a bilinear blend: the corners of a photographed board are not a parallelogram, and a blend would
    place the far rank's squares too close together.
    """
    (x0, y0), (x1, y1), (x2, y2), (x3, y3) = quad
    dx1, dy1 = x1 - x2, y1 - y2
    dx2, dy2 = x3 - x2, y3 - y2
    dx3, dy3 = x0 - x1 + x2 - x3, y0 - y1 + y2 - y3
    denominator = dx1 * dy2 - dx2 * dy1
    if denominator == 0:
        raise CornerError("the four corners do not bound a quadrilateral")
    g = (dx3 * dy2 - dx2 * dy3) / denominator
    h = (dx1 * dy3 - dx3 * dy1) / denominator
    return (x1 - x0 + g * x1, x3 - x0 + h * x3, x0,
            y1 - y0 + g * y1, y3 - y0 + h * y3, y0, g, h)


def as_quad(points: Iterable[Point]) -> Quad:
    """Four corners as the quad, refused when there are not four of them."""
    corners = [(float(x), float(y)) for x, y in points]
    if len(corners) != 4:
        raise CornerError(f"a playing surface has four corners, not {len(corners)}")
    return corners[0], corners[1], corners[2], corners[3]


def quad_from_record(quad: object, what: str) -> Quad:
    """A quad as the records write it: `{"tl": [x, y], "tr": …, "br": …, "bl": …}`, in fractions."""
    if not isinstance(quad, dict):
        raise CornerError(f"{what}: the corners are not recorded")
    points = []
    for key in CORNERS:
        point = quad.get(key)
        if (not isinstance(point, list) or len(point) != 2
                or not all(isinstance(value, (int, float)) for value in point)):
            raise CornerError(f"{what}: the {key} corner is not a point")
        x, y = float(point[0]), float(point[1])
        if not (0.0 <= x <= 1.0 and 0.0 <= y <= 1.0):
            raise CornerError(f"{what}: the {key} corner is outside the photograph")
        points.append((x, y))
    return as_quad(points)


def quad_to_record(quad: Sequence[Point], places: int = 4) -> dict[str, list[float]]:
    """The quad as the records write it: four corners by name, rounded to `places` decimals."""
    return {key: [round(x, places), round(y, places)]
            for key, (x, y) in zip(CORNERS, quad, strict=True)}


def project(homography: Sequence[float], u: float, v: float) -> Point:
    """The photograph's point for the playing surface's (u, v), through a homography."""
    a, b, c, d, e, f, g, h = homography
    denominator = g * u + h * v + 1.0
    return ((a * u + b * v + c) / denominator, (d * u + e * v + f) / denominator)


def is_light(file_index: int, rank_index: int) -> bool:
    """Whether a square is a light one: a1 is dark, so the parity of file and rank decides."""
    return (file_index + rank_index) % 2 == 1


def correlation(view: View, clip: float = 1.5) -> float:
    """How strongly the view reads as the checkerboard its coordinates say it is, -1…1.

    The correlation coefficient of the photograph's grey levels with the ±1 the squares should be,
    each clipped so that one dark piece on a light square — or one glare — cannot outweigh the rest.
    """
    samples, signs = [], []
    for file_index in range(FILES):
        for rank_index in range(RANKS):
            sign = 1.0 if is_light(file_index, rank_index) else -1.0
            for du, dv in OFFSETS:
                samples.append(view.luma((file_index + du) / FILES,
                                         1.0 - (rank_index + dv) / RANKS))
                signs.append(sign)
    count = len(samples)
    mean = sum(samples) / count
    spread = math.sqrt(sum((sample - mean) ** 2 for sample in samples) / count) or 1.0
    total = 0.0
    for sample, sign in zip(samples, signs, strict=True):
        value = sign * (sample - mean) / spread
        total += clip if value > clip else (-clip if value < -clip else value)
    return total / count


def boundary_score(view: View, vertical: bool, index: int, offset: float, tilt: float) -> float:
    """How strongly one boundary reads as a square boundary, at an offset and tilt in squares.

    A vertical boundary `index` separates file `index - 1`, which is dark where `index` is light,
    from file `index`; a horizontal one separates rank `index` below from the rank above. Reading
    the two sides and signing their difference by which side the light square is on is what makes
    this a checkerboard's opinion rather than an edge detector's: a printed border, a fold seam or
    a piece's outline is just as strong an edge and reads wrong.
    """
    total = 0.0
    for step in range(RANKS):
        across = (step + 0.5) / RANKS
        position = index / FILES + (offset + tilt * (across - 0.5)) / FILES
        if vertical:
            near = view.luma(position - REACH / FILES, across)
            far = view.luma(position + REACH / FILES, across)
            sign = 1.0 if is_light(index, RANKS - 1 - step) else -1.0
        else:
            near = view.luma(across, position - REACH / RANKS)
            far = view.luma(across, position + REACH / RANKS)
            sign = 1.0 if is_light(step, RANKS - 1 - index) else -1.0
        total += sign * (far - near)
    return total / (RANKS * 255.0)


def find_boundary(view: View, vertical: bool, index: int,
                  offset_range: float = OFFSET_RANGE, tilt_range: float = TILT_RANGE,
                  steps: tuple[int, int] = HUNT_GRID) -> tuple[float, float, float]:
    """The offset and tilt at which boundary `index` reads best, in squares: score, offset, tilt."""
    best = (-1e9, 0.0, 0.0)
    offset_step = 2 * offset_range / steps[0]
    tilt_step = 2 * tilt_range / steps[1]
    for offset_index in range(steps[0] + 1):
        offset = -offset_range + offset_index * offset_step
        for tilt_index in range(steps[1] + 1):
            tilt = -tilt_range + tilt_index * tilt_step
            value = boundary_score(view, vertical, index, offset, tilt)
            if value > best[0]:
                best = (value, offset, tilt)
    for _ in range(HUNT_REFINEMENTS):
        offset_step /= 4
        tilt_step /= 4
        around_offset, around_tilt = best[1], best[2]
        for offset_index in range(-4, 5):
            offset = around_offset + offset_index * offset_step
            for tilt_index in range(-4, 5):
                tilt = around_tilt + tilt_index * tilt_step
                value = boundary_score(view, vertical, index, offset, tilt)
                if value > best[0]:
                    best = (value, offset, tilt)
    return best


def _solve(matrix: list[list[float]], vector: list[float]) -> list[float]:
    """Gaussian elimination with partial pivoting, for the small dense systems a fit makes."""
    size = len(vector)
    rows = [row[:] + [vector[i]] for i, row in enumerate(matrix)]
    for column in range(size):
        pivot = max(range(column, size), key=lambda row: abs(rows[row][column]))
        rows[column], rows[pivot] = rows[pivot], rows[column]
        if abs(rows[column][column]) < 1e-12:
            raise CornerError("the boundaries found do not settle a grid")
        for row in range(column + 1, size):
            factor = rows[row][column] / rows[column][column]
            if factor:
                for entry in range(column, size + 1):
                    rows[row][entry] -= factor * rows[column][entry]
    solution = [0.0] * size
    for row in range(size - 1, -1, -1):
        total = rows[row][size] - sum(rows[row][entry] * solution[entry]
                                      for entry in range(row + 1, size))
        solution[row] = total / rows[row][row]
    return solution


def homography_through(pairs: Sequence[tuple[Point, Point]],
                       weights: Sequence[float] | None = None) -> tuple[float, ...]:
    """The least-squares homography taking each (u, v) to its (x, y), as eight coefficients."""
    if weights is None:
        weights = [1.0] * len(pairs)
    rows: list[tuple[list[float], float, float]] = []
    for ((u, v), (x, y)), weight in zip(pairs, weights, strict=True):
        rows.append(([u, v, 1.0, 0.0, 0.0, 0.0, -u * x, -v * x], x, weight))
        rows.append(([0.0, 0.0, 0.0, u, v, 1.0, -u * y, -v * y], y, weight))
    normal = [[sum(weight * row[i] * row[j] for row, _, weight in rows) for j in range(8)]
              for i in range(8)]
    vector = [sum(weight * row[i] * value for row, value, weight in rows) for i in range(8)]
    return tuple(_solve(normal, vector))


def robust_homography(pairs: Sequence[tuple[Point, Point]],
                      rounds: int = 3) -> tuple[float, ...]:
    """The homography through the lattice, reweighted so one badly read boundary cannot bend it."""
    weights = [1.0] * len(pairs)
    fitted = homography_through(pairs, weights)
    for _ in range(rounds):
        residuals = []
        for (u, v), (x, y) in pairs:
            at_x, at_y = project(fitted, u, v)
            residuals.append(math.hypot(at_x - x, at_y - y))
        ordered = sorted(residuals)
        scale = ordered[len(ordered) // 2] or 1e-6
        weights = [1.0 / (1.0 + (residual / scale) ** 2) for residual in residuals]
        fitted = homography_through(pairs, weights)
    return fitted


def intersections(vertical: dict[int, tuple[float, float, float]],
                  horizontal: dict[int, tuple[float, float, float]]) -> list[tuple[Point, Point]]:
    """Where the boundaries found cross, as lattice point → point of the current frame.

    Each boundary is `u = index/8 + offset + tilt (v - 1/2)`, so two of them are a pair of linear
    equations; solving the pair is where the lattice point they cross at comes from.
    """
    pairs = []
    for across_index, (_, across_offset, across_tilt) in vertical.items():
        for down_index, (_, down_offset, down_tilt) in horizontal.items():
            u = (across_index / FILES
                 + across_offset / FILES
                 + across_tilt / FILES * (down_index / RANKS + down_offset / RANKS
                                           - down_tilt / RANKS * 0.5 - 0.5))
            u /= 1.0 - across_tilt / FILES * down_tilt / RANKS
            v = down_index / RANKS + (down_offset + down_tilt * (u - 0.5)) / RANKS
            pairs.append(((across_index / FILES, down_index / RANKS), (u, v)))
    return pairs


def measure(view: View) -> dict[tuple[bool, int], tuple[float, float, float]]:
    """Where every boundary of the 8×8 lattice reads best in this view: score, offset, tilt."""
    return {(vertical, index): find_boundary(view, vertical, index)
            for vertical in (True, False) for index in BOUNDARIES}


def settled(found: dict[tuple[bool, int], tuple[float, float, float]]
            ) -> dict[tuple[bool, int], float]:
    """The boundaries the photograph can settle, and how far from where the corners put them.

    A boundary the pieces cover, or one under glare, reads weakly and would drag the corners to
    where the pieces are rather than to where the squares are; those are dropped here.
    """
    scores = sorted(entry[0] for entry in found.values())
    floor = WEAK_BOUNDARY * scores[len(scores) // 2]
    return {key: entry[1] for key, entry in found.items() if entry[0] >= floor}


def fit(prior: Sequence[Point], view_of: Callable[[Quad], View], rounds: int = 5) -> Fit:
    """Refine the four corners against the board's own square lines.

    `view_of` builds the view of a candidate quad: the fitting asks it for one per candidate, so the
    photograph is only warped for the corners it actually keeps.
    """
    state = as_quad(prior)
    view = view_of(state)
    before = best = correlation(view)
    if best <= 0.0:
        raise CornerError(
            f"the corners given read as no checkerboard at all ({best:.2f}); they are not the "
            "playing surface")
    found = measure(view)
    for _ in range(rounds):
        usable = settled(found)
        vertical = {index: found[(True, index)] for index in BOUNDARIES
                    if (True, index) in usable}
        horizontal = {index: found[(False, index)] for index in BOUNDARIES
                      if (False, index) in usable}
        if len(vertical) < FEWEST_BOUNDARIES or len(horizontal) < FEWEST_BOUNDARIES:
            break
        lattice = robust_homography(intersections(vertical, horizontal))
        here = coefficients(state)
        candidate = as_quad(project(here, u, v) for u, v in
                            (project(lattice, 0.0, 0.0), project(lattice, 1.0, 0.0),
                             project(lattice, 1.0, 1.0), project(lattice, 0.0, 1.0)))
        if any(not 0.0 <= coordinate <= 1.0 for point in candidate for coordinate in point):
            break
        candidate_view = view_of(candidate)
        value = correlation(candidate_view)
        if value <= best + 1e-4:
            break
        state, view, best = candidate, candidate_view, value
        found = measure(view)
    return Fit(quad=state, correlation=best, before=before, boundaries=settled(found))
