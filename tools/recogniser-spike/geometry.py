"""OpenCV board finding, corner refinement and perspective warp (spike prototype).

The production recogniser lives behind the Kotlin ``BoardRecogniser`` seam (#7).  This
module is the measured prototype that tells us which geometry to pin; it is deliberately
plain Python so the numbers in ``README.md`` can be reproduced without an Android build.

Pipeline
--------
1. Downscale the photo so the longest side is 1100 px.
2. Propose quadrilaterals: adaptive thresholds, Canny edges, a 9x9 close, then
   ``approxPolyDP`` (falling back to ``minAreaRect``), keeping contours larger than 5% of
   the image.
3. Score each proposal by checkerboard contrast (8x8 cell means, alternating signs) times
   the square root of the board area.  Keep the best few.
4. Refine the best few: warp to 800x800, fit nine equally spaced grid lines to the Sobel
   column/row profiles, then pin the grid phase by maximising the checker contrast over the
   two half-square phases and a small offset/spacing window.
5. Return the playing-surface quad in full-resolution pixels, ordered top-left,
   top-right, bottom-right, bottom-left.

The warp maps the playing surface to a 4-square margin on a 1600x1600 canvas, so crops that
reach outside the board (the occupancy crop, the piece crop's above-margin) have pixels.
"""

from __future__ import annotations

import cv2
import numpy as np

DETECT_SIZE = 1100
REFINE_SIZE = 800
CANVAS = 1600
SQUARE_PX = 100
MARGIN_SQUARES = 4


class BoardNotFound(Exception):
    """No quadrilateral with a checkerboard on it was found in the photo."""


def order_corners(points: np.ndarray) -> np.ndarray:
    """Order four points top-left, top-right, bottom-right, bottom-left."""
    points = np.asarray(points, dtype=np.float32).reshape(4, 2)
    total = points.sum(axis=1)
    diff = np.diff(points, axis=1).ravel()
    return np.array(
        [
            points[np.argmin(total)],
            points[np.argmin(diff)],
            points[np.argmax(total)],
            points[np.argmax(diff)],
        ],
        dtype=np.float32,
    )


def _is_board_shaped(quad: np.ndarray) -> bool:
    if not cv2.isContourConvex(quad.astype(np.int32)):
        return False
    return all(
        np.linalg.norm(quad[i] - quad[j]) >= 8
        for i in range(4)
        for j in range(i + 1, 4)
    )


def _homography(quad: np.ndarray, size: int) -> np.ndarray:
    destination = np.array(
        [[0, 0], [size - 1, 0], [size - 1, size - 1], [0, size - 1]], np.float32
    )
    return cv2.getPerspectiveTransform(np.asarray(quad, np.float32), destination)


def _checker_contrast(cells: np.ndarray) -> float:
    """How strongly the eight-by-eight cells alternate light/dark."""
    signs = np.array([[(-1) ** (row + col) for col in range(8)] for row in range(8)])
    return float(abs((cells * signs).mean()) / (cells.mean() + 1e-6))


def _cells_at(integral: np.ndarray, ox: float, oy: float, sx: float, sy: float) -> np.ndarray:
    """Mean brightness of the 64 cells of a grid, from an integral image."""
    xs = np.clip(np.round(ox + np.arange(9) * sx).astype(int), 0, integral.shape[1] - 1)
    ys = np.clip(np.round(oy + np.arange(9) * sy).astype(int), 0, integral.shape[0] - 1)
    cells = np.empty((8, 8), np.float32)
    for row in range(8):
        for col in range(8):
            left, right = xs[col], xs[col + 1]
            top, bottom = ys[row], ys[row + 1]
            area = max(1, (right - left) * (bottom - top))
            cells[row, col] = (
                integral[bottom, right]
                - integral[top, right]
                - integral[bottom, left]
                + integral[top, left]
            ) / area
    return cells


def _warp_gray(gray: np.ndarray, quad: np.ndarray, size: int) -> np.ndarray:
    return cv2.warpPerspective(gray, _homography(quad, size), (size, size))


def _fit_lines(profile: np.ndarray, size: int) -> tuple[float, float]:
    """Fit nine equally spaced lines to a 1-D edge profile: (offset, spacing)."""
    profile = profile.astype(np.float64)
    profile /= profile.max() + 1e-9
    best = (-1.0, 0.0, size / 8.0)
    for spacing in np.arange(80.0, 120.0, 0.5):
        span = 8 * spacing
        for offset in np.arange(0.0, size - span, 1.0):
            score = sum(
                profile[max(0, int(round(offset + k * spacing)) - 1) : int(round(offset + k * spacing)) + 2].max()
                for k in range(9)
            )
            if score > best[0]:
                best = (score, offset, spacing)
    return best[1], best[2]


def _refine(gray: np.ndarray, quad: np.ndarray) -> tuple[np.ndarray, float]:
    """Refine [quad] so the nine grid lines sit on square boundaries, and pin the phase."""
    size = REFINE_SIZE
    warp = _warp_gray(gray, quad, size)
    gx = np.abs(cv2.Sobel(warp, cv2.CV_32F, 1, 0, ksize=3)).sum(axis=0)
    gy = np.abs(cv2.Sobel(warp, cv2.CV_32F, 0, 1, ksize=3)).sum(axis=1)
    ox, sx = _fit_lines(gx, size)
    oy, sy = _fit_lines(gy, size)

    # The line fit can lock onto piece bases instead of square boundaries, and a one-square
    # shift cannot be seen in the checker pattern.  Search the two half-square phases and a
    # small window around the fitted grid, keeping the phase with the strongest checker.
    integral = cv2.integral(warp.astype(np.float64))
    best = (-1.0, ox, oy, sx, sy)
    for phase_x in (0.0, sx / 2.0):
        for phase_y in (0.0, sy / 2.0):
            for dx in np.arange(-6.0, 6.01, 2.0):
                for dy in np.arange(-6.0, 6.01, 2.0):
                    cx = ox + phase_x + dx
                    cy = oy + phase_y + dy
                    for dsx in (sx - 3.0, sx - 1.5, sx, sx + 1.5, sx + 3.0):
                        for dsy in (sy - 3.0, sy - 1.5, sy, sy + 1.5, sy + 3.0):
                            if cx < 0 or cy < 0 or cx + 8 * dsx > size - 1 or cy + 8 * dsy > size - 1:
                                continue
                            contrast = _checker_contrast(_cells_at(integral, cx, cy, dsx, dsy))
                            if contrast > best[0]:
                                best = (contrast, cx, cy, dsx, dsy)

    _, ox, oy, sx, sy = best
    source = np.array(
        [[ox, oy], [ox + 8 * sx, oy], [ox + 8 * sx, oy + 8 * sy], [ox, oy + 8 * sy]],
        np.float32,
    )
    inverse = np.linalg.inv(_homography(quad, size))
    refined = cv2.perspectiveTransform(source.reshape(1, 4, 2), inverse).reshape(4, 2)
    return order_corners(refined), best[0]


def _proposals(gray: np.ndarray) -> list[np.ndarray]:
    height, width = gray.shape
    blur = cv2.GaussianBlur(gray, (5, 5), 0)
    masks = [
        cv2.adaptiveThreshold(
            blur, 255, cv2.ADAPTIVE_THRESH_GAUSSIAN_C, cv2.THRESH_BINARY_INV, block, 4
        )
        for block in (21, 31, 51, 81, 121)
    ]
    masks += [cv2.Canny(blur, 30, 90), cv2.Canny(blur, 60, 180)]

    found: list[np.ndarray] = []
    for mask in masks:
        closed = cv2.morphologyEx(mask, cv2.MORPH_CLOSE, np.ones((9, 9), np.uint8))
        contours, _ = cv2.findContours(closed, cv2.RETR_LIST, cv2.CHAIN_APPROX_SIMPLE)
        for contour in contours:
            if cv2.contourArea(contour) < 0.05 * width * height:
                continue
            perimeter = cv2.arcLength(contour, True)
            quad = None
            for epsilon in (0.01, 0.02, 0.03, 0.05, 0.08, 0.12):
                approx = cv2.approxPolyDP(contour, epsilon * perimeter, True)
                if len(approx) == 4:
                    quad = order_corners(approx.reshape(4, 2))
                    break
            if quad is None:
                quad = order_corners(cv2.boxPoints(cv2.minAreaRect(contour)))
            if _is_board_shaped(quad):
                if not any(np.allclose(quad, other, atol=10) for other in found):
                    found.append(quad)
    return found


def _score(gray: np.ndarray, quad: np.ndarray) -> float:
    """Checker contrast at a fixed eight-by-eight grid, weighted by board area."""
    warp = _warp_gray(gray, quad, REFINE_SIZE)
    step = REFINE_SIZE // 8
    integral = cv2.integral(warp.astype(np.float64))
    contrast = _checker_contrast(_cells_at(integral, 0, 0, step, step))
    area = abs(cv2.contourArea(quad)) / (gray.shape[0] * gray.shape[1])
    return contrast * float(np.sqrt(area))


def find_board(image_bgr: np.ndarray) -> tuple[np.ndarray, dict]:
    """Find the playing surface in [image_bgr].

    Returns the quad in the photo's pixels (top-left, top-right, bottom-right, bottom-left)
    and a small diagnostics dictionary (checker contrast and board area fraction).
    Raises [BoardNotFound] when no proposal looks like a board.
    """
    gray = cv2.cvtColor(image_bgr, cv2.COLOR_BGR2GRAY)
    height, width = gray.shape
    scale = DETECT_SIZE / max(height, width)
    small = (
        cv2.resize(gray, (int(width * scale), int(height * scale)), interpolation=cv2.INTER_AREA)
        if scale < 1.0
        else gray
    )

    proposals = _proposals(small)
    if not proposals:
        raise BoardNotFound("no quadrilateral covered 5% of the photo")

    ranked = sorted(proposals, key=lambda quad: _score(small, quad), reverse=True)[:8]
    best_score = -1.0
    best_quad = None
    best_contrast = 0.0
    for proposal in ranked:
        quad, contrast = _refine(small, proposal)
        area = abs(cv2.contourArea(quad)) / (small.shape[0] * small.shape[1])
        score = contrast * float(np.sqrt(area))
        if score > best_score:
            best_score, best_quad, best_contrast = score, quad, contrast

    if best_quad is None:
        raise BoardNotFound("no proposal survived grid refinement")

    full_quad = order_corners(best_quad / (scale if scale < 1.0 else 1.0))
    area = abs(cv2.contourArea(best_quad)) / (small.shape[0] * small.shape[1])
    top_left, top_right, bottom_right, bottom_left = full_quad
    far = float(np.linalg.norm(top_right - top_left))
    near = float(np.linalg.norm(bottom_right - bottom_left))
    return full_quad, {
        "score": best_score,
        "checker": best_contrast,
        "area": area,
        "tilt": far / near if near else 1.0,
    }


def above_margin(tilt: float) -> float:
    """How far above its square a piece is cropped, in squares, from the board's perspective.

    A piece is a vertical object: at a low camera angle its top projects well above the
    playing surface, while from directly overhead it sits inside its square.  The ratio of the
    far and near edge lengths of the board is a cheap measure of that angle.  The measured
    endpoints of this rule are in ``README.md``: 1.0 (overhead) -> 0.1 squares, 0.9 -> 1.0.
    """
    return min(1.0, max(0.1, 10.0 * (1.0 - tilt)))


def warp_board(image_bgr: np.ndarray, quad: np.ndarray) -> np.ndarray:
    """Rectify the playing surface onto [CANVAS] with the four-square margin."""
    origin = MARGIN_SQUARES * SQUARE_PX
    destination = np.array(
        [
            [origin, origin],
            [origin + 8 * SQUARE_PX, origin],
            [origin + 8 * SQUARE_PX, origin + 8 * SQUARE_PX],
            [origin, origin + 8 * SQUARE_PX],
        ],
        np.float32,
    )
    matrix = cv2.getPerspectiveTransform(np.asarray(quad, np.float32), destination)
    return cv2.warpPerspective(image_bgr, matrix, (CANVAS, CANVAS))


def occupancy_crop(warp: np.ndarray, row: int, col: int) -> np.ndarray:
    """chesscog's occupancy crop: two-by-two squares starting half a square before [row], [col]."""
    origin = MARGIN_SQUARES * SQUARE_PX
    x1 = origin + int(SQUARE_PX * (col - 0.5))
    y1 = origin + int(SQUARE_PX * (row - 0.5))
    x2 = origin + int(SQUARE_PX * (col + 1.5))
    y2 = origin + int(SQUARE_PX * (row + 1.5))
    return warp[max(0, y1) : min(CANVAS, y2), max(0, x1) : min(CANVAS, x2)]


def piece_crop(
    warp: np.ndarray,
    row: int,
    col: int,
    *,
    tilt: float = 1.0,
    side: float = 0.1,
    below: float = 0.05,
) -> np.ndarray:
    """The square plus a margin, wide enough for a piece that rises above the far edge.

    At low camera angles the top of a far-rank piece projects above the playing surface, so
    a crop of the square alone loses its head.  One square of above-margin recovers it; the
    measured comparison of this crop with the square alone is in ``README.md``.
    """
    origin = MARGIN_SQUARES * SQUARE_PX
    above = above_margin(tilt)
    x0 = origin + col * SQUARE_PX
    y0 = origin + row * SQUARE_PX
    x1 = max(0, int(x0 - side * SQUARE_PX))
    x2 = min(CANVAS, int(x0 + (1 + side) * SQUARE_PX))
    y1 = max(0, int(y0 - above * SQUARE_PX))
    y2 = min(CANVAS, int(y0 + (1 + below) * SQUARE_PX))
    return warp[y1:y2, x1:x2]


def square_name(row: int, col: int, orientation: str) -> str:
    """Algebraic name of a board cell for an orientation."""
    if orientation == "WHITE_AT_BOTTOM":
        return f"{chr(ord('a') + col)}{8 - row}"
    return f"{chr(ord('a') + (7 - col))}{row + 1}"
