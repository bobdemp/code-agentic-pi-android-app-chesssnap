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

#: Pillow reads a photograph, so the tests that go through it stand down where it is not installed.
try:
    from detector_corpus.photos import perspective

    HAVE_PILLOW = True
except ImportError:
    HAVE_PILLOW = False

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

    def test_the_evidence_is_the_boundaries_the_photograph_can_settle(self) -> None:
        # Every square of the far rank holds a piece, which hides that rank's boundary: what the fit
        # reports as evidence is the boundaries it could read, and never more than there are.
        pieces = tuple((file_index, 7) for file_index in range(grid.FILES))
        fitted = grid.fit(PRIOR, view_of(photograph(TRUE, pieces=pieces)))

        self.assertTrue(fitted.boundaries, "the fit records no boundary evidence")
        self.assertLessEqual(len(fitted.boundaries), 2 * len(grid.BOUNDARIES))
        self.assertLess(fitted.worst_boundary, 0.25)

    def test_the_worst_boundary_is_a_distance_and_not_a_direction(self) -> None:
        # A grid whose boundaries all sit to one side is as far off as one split either side of it.
        findings = grid.Fit(quad=TRUE, correlation=0.9, before=0.4,
                            boundaries={(True, 1): -0.3, (True, 2): 0.1})

        self.assertAlmostEqual(0.3, findings.worst_boundary)


class WhatCountsAsSettled(unittest.TestCase):
    """A boundary the photograph cannot settle is dropped, not reported and not fitted on."""

    def readings(self, **overrides) -> dict[tuple[bool, int], grid.Boundary]:
        found = {}
        for vertical in (True, False):
            for index in grid.BOUNDARIES:
                found[(vertical, index)] = grid.Boundary(
                    score=overrides.get("score", 0.4), offset=overrides.get("offset", 0.02),
                    tilt=overrides.get("tilt", 0.05))
        return found

    def test_a_weak_boundary_is_dropped(self) -> None:
        found = self.readings()
        found[(True, 4)] = grid.Boundary(score=0.05, offset=0.02, tilt=0.05)

        settled = grid.settled(found)

        self.assertNotIn((True, 4), settled)
        self.assertEqual(13, len(settled))

    def test_a_reading_that_leans_away_from_its_neighbours_is_dropped(self) -> None:
        # A frame still slightly rotated leans every boundary of a direction together; one that
        # leans by itself has run off along a rank of pieces.
        found = self.readings(tilt=0.9)
        found[(False, 3)] = grid.Boundary(score=0.4, offset=0.02, tilt=-1.4)

        settled = grid.settled(found)

        self.assertNotIn((False, 3), settled)
        self.assertIn((False, 2), settled, "the lean the frame has is kept")

    def test_each_direction_is_judged_against_its_own_lean(self) -> None:
        found = {}
        for index in grid.BOUNDARIES:
            found[(True, index)] = grid.Boundary(score=0.4, offset=0.0, tilt=0.9)
            found[(False, index)] = grid.Boundary(score=0.4, offset=0.0, tilt=-0.9)

        self.assertEqual(14, len(grid.settled(found)),
                         "two directions leaning apart is the frame, not a bad reading")


class TheLattice(unittest.TestCase):
    def test_boundaries_that_are_already_right_cross_at_the_lattice(self) -> None:
        straight = {index: grid.Boundary(0.4, 0.0, 0.0) for index in grid.BOUNDARIES}

        pairs = grid.intersections(straight, straight)

        self.assertEqual(len(grid.BOUNDARIES) ** 2, len(pairs))
        for (u, v), (x, y) in pairs:
            self.assertAlmostEqual(u, x, places=9)
            self.assertAlmostEqual(v, y, places=9)

    def test_a_homography_is_recovered_from_its_own_lattice(self) -> None:
        pairs = [((u, v), grid.project(grid.coefficients(TRUE), u, v))
                 for u in (i / grid.FILES for i in grid.BOUNDARIES)
                 for v in (j / grid.RANKS for j in grid.BOUNDARIES)]

        recovered = grid.homography_through(pairs)

        for corner, (u, v) in zip(TRUE, ((0, 0), (1, 0), (1, 1), (0, 1)), strict=True):
            x, y = grid.project(recovered, u, v)
            self.assertAlmostEqual(corner[0], x, places=6)
            self.assertAlmostEqual(corner[1], y, places=6)

    def test_one_wild_boundary_does_not_bend_the_homography(self) -> None:
        homography = grid.coefficients(TRUE)
        pairs = [((u, v), grid.project(homography, u, v))
                 for u in (i / grid.FILES for i in grid.BOUNDARIES)
                 for v in (j / grid.RANKS for j in grid.BOUNDARIES)]
        # One boundary found half a square from where it belongs, as a rank of pieces makes it.
        pairs = [((u, v), (x, y + (0.06 if j == 2 else 0.0)))
                 for j, ((u, v), (x, y)) in enumerate(pairs)]

        recovered = grid.robust_homography(pairs)

        for corner, (u, v) in zip(TRUE, ((0, 0), (1, 0), (1, 1), (0, 1)), strict=True):
            x, y = grid.project(recovered, u, v)
            self.assertAlmostEqual(corner[0], x, places=3)
            self.assertAlmostEqual(corner[1], y, places=3)


@unittest.skipUnless(HAVE_PILLOW, "Pillow is needed to read a photograph")
class ThePhotographBackedView(unittest.TestCase):
    def test_the_canvas_shows_the_playing_surface_its_corners_bound(self) -> None:
        # Pillow maps a canvas pixel to a photograph pixel, so the coefficient list has to put the
        # canvas's own corners on the photograph's: get this wrong and every luma the fitting
        # reads is a photograph of somewhere else.
        canvas, margin = 100, 0.10
        coefficients = perspective((1000, 800), TRUE, canvas, margin)

        def canvas_to_photograph(x: float, y: float) -> tuple[float, float]:
            a, b, c, d, e, f, g, h = coefficients
            zero = g * x + h * y + 1.0
            return ((a * x + b * y + c) / zero, (d * x + e * y + f) / zero)

        scale = (1.0 + 2 * margin) / canvas
        for corner, (u, v) in zip(TRUE, ((0, 0), (1, 0), (1, 1), (0, 1)), strict=True):
            x, y = canvas_to_photograph((u + margin) / scale, (v + margin) / scale)
            self.assertAlmostEqual(corner[0] * 1000, x, places=4)
            self.assertAlmostEqual(corner[1] * 800, y, places=4)


if __name__ == "__main__":
    unittest.main()
