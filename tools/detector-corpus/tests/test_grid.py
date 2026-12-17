"""The playing surface's grid, fitted to the board's own square lines.

The photographs this fitting works on are committed, and the claims about them are checked against
the owners' boards in `test_annotation.py`. These tests take the fitting apart on a board they can
compute: a checkerboard whose colours are known exactly, photographed through a quad that is known
exactly, so "the corners the fitting finds" can be compared with the corners the squares are really
on. What the photograph carries beyond the squares — a printed border, the fold seam, pieces, a
lighting gradient — is there on purpose: a boundary has to be chosen for separating light from dark
in the order a square boundary must, not because it is an edge.
"""
from __future__ import annotations

import unittest

import support  # noqa: F401 — puts the tooling on the import path
from detector_corpus import grid
from detector_corpus.grid import CornerError

LIGHT = 205.0
DARK = 55.0
SURROUND = 120.0
BORDER = 35.0
SEAM = 30.0

#: The playing surface of a board photographed at an angle: a trapezoid, its near edge wider than
#: its far edge, and turned a little within the frame.
TRUE: grid.Quad = ((0.19, 0.13), (0.79, 0.16), (0.87, 0.90), (0.13, 0.86))

#: What the Recogniser tends to return for that board: an upright rectangle over the playing
#: surface's bounds, taking no account of the perspective — up to half a square out at the corners.
PRIOR: grid.Quad = ((0.19, 0.15), (0.80, 0.17), (0.80, 0.87), (0.19, 0.84))


def invert(homography) -> tuple[float, ...]:
    """The inverse of a homography, as the same eight coefficients."""
    a, b, c, d, e, f, g, h = homography
    det = (a * (e - f * h) - b * (d - f * g) + c * (d * h - e * g))
    ia = (e - f * h) / det
    ib = (c * h - b) / det
    ic = (b * f - c * e) / det
    id_ = (f * g - d) / det
    ie = (a - c * g) / det
    iff = (c * d - a * f) / det
    ig = (d * h - e * g) / det
    ih = (b * g - a * h) / det
    iz = (a * e - b * d) / det
    return (ia / iz, ib / iz, ic / iz, id_ / iz, ie / iz, iff / iz, ig / iz, ih / iz)


def photograph(quad: grid.Quad, pieces: tuple[tuple[int, int], ...] = ()) -> grid.View:
    """A photograph of a board whose playing surface is `quad`, with the traps a real one has."""
    inverse = invert(grid.coefficients(quad))

    def luma(x: float, y: float) -> float:
        u, v = grid.project(inverse, x, y)
        if abs(u - 0.5) < 0.008 and -0.02 <= v <= 1.02:
            return SEAM
        if -0.08 < u < 1.08 and -0.08 < v < 1.08:
            if not (0.0 <= u < 1.0 and 0.0 <= v < 1.0):
                return BORDER
            file_index = min(int(u * grid.FILES), grid.FILES - 1)
            rank_index = grid.RANKS - 1 - min(int(v * grid.RANKS), grid.RANKS - 1)
            value = LIGHT if grid.is_light(file_index, rank_index) else DARK
            for piece_file, piece_rank in pieces:
                du = u * grid.FILES - (piece_file + 0.5)
                dv = v * grid.RANKS - (piece_rank + 0.5)
                if du * du + dv * dv < 0.09:
                    return DARK * 0.8
        # A board under uneven light: brighter at the top-left than the bottom-right.
        return SURROUND if not (0.0 <= u < 1.0 and 0.0 <= v < 1.0) else value * (1.15 - 0.3 * y)

    return AdHoc(luma)


class AdHoc(grid.View):
    """A view answered by a function of the playing surface's own coordinates."""

    def __init__(self, luma) -> None:
        self._luma = luma

    def luma(self, u: float, v: float) -> float:
        return self._luma(u, v)


def view_of(photo: grid.View):
    """The view of `photo` through a candidate quad: the picture a rectifying warp would build."""
    def build(quad: grid.Quad) -> grid.View:
        homography = grid.coefficients(quad)
        return AdHoc(lambda u, v: photo.luma(*grid.project(homography, u, v)))
    return build


def furthest(a: grid.Quad, b: grid.Quad) -> float:
    """How far apart two quads are at their corners, in squares."""
    cell = abs(a[1][0] - a[0][0]) / grid.FILES
    return max(abs(p[0] - q[0]) + abs(p[1] - q[1]) for p, q in zip(a, b, strict=True)) / 2 / cell


class Geometry(unittest.TestCase):
    def test_the_corners_map_to_themselves(self) -> None:
        homography = grid.coefficients(TRUE)

        lattice = ((0.0, 0.0), (1.0, 0.0), (1.0, 1.0), (0.0, 1.0))
        for corner, (u, v) in zip(TRUE, lattice, strict=True):
            with self.subTest(corner=corner):
                x, y = grid.project(homography, u, v)
                self.assertAlmostEqual(corner[0], x, places=6)
                self.assertAlmostEqual(corner[1], y, places=6)

    def test_the_middle_of_the_board_is_the_middle_of_the_projected_quad(self) -> None:
        # A homography, not a blend: the centre is the average of the corners only for a
        # parallelogram, and this board is not one. Projected, it is inside the quad.
        x, y = grid.project(grid.coefficients(TRUE), 0.5, 0.5)
        self.assertTrue(min(p[0] for p in TRUE) < x < max(p[0] for p in TRUE))
        self.assertTrue(min(p[1] for p in TRUE) < y < max(p[1] for p in TRUE))

    def test_a_square_is_light_or_dark_by_its_parity_from_a1(self) -> None:
        self.assertFalse(grid.is_light(0, 0), "a1 is a dark square")
        self.assertTrue(grid.is_light(1, 0), "b1 is light")
        self.assertTrue(grid.is_light(0, 1), "a2 is light")
        self.assertTrue(grid.is_light(7, 0), "h1 is light, eight files on from a1")
        self.assertFalse(grid.is_light(7, 1), "h2 is dark")

    def test_four_corners_are_needed_and_inside_the_photograph(self) -> None:
        record = {"tl": [0.1, 0.1], "tr": [0.9, 0.1], "br": [0.9, 0.9], "bl": [0.1, 0.9]}
        self.assertEqual(4, len(grid.quad_from_record(record, "a board")))

        outside = dict(record, bl=[1.2, 0.9])
        with self.assertRaises(CornerError) as raised:
            grid.quad_from_record(outside, "a board")
        self.assertIn("outside the photograph", str(raised.exception))

        with self.assertRaises(CornerError):
            grid.quad_from_record({"tl": [0.1, 0.1]}, "a board")


class TheCheckerboardRead(unittest.TestCase):
    def test_a_grid_on_the_squares_reads_as_a_checkerboard(self) -> None:
        view = view_of(photograph(TRUE))(TRUE)

        self.assertGreater(grid.correlation(view), 0.9)

    def test_a_grid_half_a_square_off_reads_as_no_checkerboard_at_all(self) -> None:
        cell = (TRUE[1][0] - TRUE[0][0]) / grid.FILES
        shifted = grid.as_quad((x + 1.0 * cell, y) for x, y in TRUE)

        on = grid.correlation(view_of(photograph(TRUE))(TRUE))
        off = grid.correlation(view_of(photograph(TRUE))(shifted))

        self.assertLess(off, 0.2, "a whole square out, the checkerboard is inverted")
        self.assertLess(off, on - 0.6)

    def test_a_boundary_reads_best_where_the_squares_are(self) -> None:
        # The d/e boundary is also where the board folds, so a seam runs along it: the two have to
        # read as the one boundary rather than as a dark line the grid could ride.
        view = view_of(photograph(TRUE))(TRUE)

        on_the_squares = grid.boundary_score(view, True, 4, 0.0, 0.0)

        self.assertGreater(on_the_squares, 0.2)
        self.assertGreater(on_the_squares, grid.boundary_score(view, True, 4, 0.25, 0.0))
        self.assertGreater(on_the_squares, grid.boundary_score(view, True, 4, -0.25, 0.0))

    def test_the_printed_border_does_not_read_as_a_boundary(self) -> None:
        # The border is the strongest edge in the photograph and it is not a square boundary: a
        # boundary score signs the crossing by which side is light, and the border has no such side.
        view = view_of(photograph(TRUE))(TRUE)
        border = -0.06  # just outside the playing surface, where the printed border is

        self.assertGreater(grid.boundary_score(view, True, 4, 0.0, 0.0),
                           grid.boundary_score(view, True, 0, border * grid.FILES, 0.0))


class TheFit(unittest.TestCase):
    def test_the_corners_come_back_from_the_recognisers_rectangle(self) -> None:
        photo = photograph(TRUE)
        fitted = grid.fit(PRIOR, view_of(photo))

        self.assertLess(furthest(fitted.quad, TRUE), 0.2,
                        f"the fit found {fitted.quad}, which is not the playing surface {TRUE}")
        self.assertGreater(fitted.correlation, fitted.before + 0.2)

    def test_the_fit_holds_on_a_board_of_pieces(self) -> None:
        # The starting position: every square on the border ranks holds a piece, which hides most of
        # the boundaries that would otherwise pin the far and near ranks.
        pieces = tuple((file_index, rank_index)
                       for file_index in range(grid.FILES) for rank_index in (0, 1, 6, 7))
        photo = photograph(TRUE, pieces=pieces)
        fitted = grid.fit(PRIOR, view_of(photo))

        self.assertLess(furthest(fitted.quad, TRUE), 0.25,
                        f"the fit found {fitted.quad}, which is not the playing surface {TRUE}")
        self.assertLess(fitted.worst_boundary, 0.25)

    def test_the_fit_leaves_a_grid_that_already_follows_the_squares_alone(self) -> None:
        photo = photograph(TRUE)
        settled = grid.fit(TRUE, view_of(photo))

        self.assertLess(furthest(settled.quad, TRUE), 0.15)

    def test_corners_that_are_no_board_are_refused(self) -> None:
        flat = ((0.2, 0.2), (0.8, 0.2), (0.8, 0.8), (0.2, 0.8))
        dark = AdHoc(lambda u, v: 40.0)

        with self.assertRaises(CornerError) as raised:
            grid.fit(flat, lambda quad: dark)
        self.assertIn("no checkerboard", str(raised.exception))

    def test_the_boundaries_the_photograph_cannot_settle_are_reported(self) -> None:
        photo = photograph(TRUE)
        fitted = grid.fit(PRIOR, view_of(photo))

        self.assertTrue(fitted.boundaries, "the fit records no boundary evidence")
        self.assertLessEqual(fitted.worst_boundary, max(fitted.boundaries.values()) + 1e-9)


if __name__ == "__main__":
    unittest.main()
