package com.chesssnap.recognition

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.RotatedRect
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * Where the board is in a photo, and the grid on it: the geometry the spike pinned
 * (`tools/recogniser-spike/geometry.py`, measured in #6) as the Recogniser's first stage.
 *
 * The pipeline is the spike's, in its order, with the grid search the outline needed to be durable:
 *
 * 1. The photo is downscaled so its longest side is [DETECT_SIZE]: detection is a contour hunt, and
 *    the extra pixels cost time without changing which quadrilaterals come out.
 * 2. Quadrilaterals are proposed from five adaptive thresholds and two Canny pairs, approximated from
 *    each large contour, and scored by checkerboard contrast times √area. A proposal bigger than the
 *    board — the photo's frame, or the rail around the squares — earns its place in that ranking on
 *    area, and the grid inside it is what the next step goes looking for.
 * 3. The best few are refined: nine equally spaced grid lines are fitted to the Sobel column and row
 *    profiles, and then the grid itself is searched — both half-square phases, a whole cell either way,
 *    and a fifth either way of the fitted spacing — for the one the checkerboard agrees with most,
 *    scored on its symmetry and on how much of the region's edge energy its own lines account for. A
 *    grid that stopped inside the board is continued outwards a cell at a time for as long as the
 *    squares beyond it alternate ([continuedOutward]), and the photo is read again around the result so
 *    that it is the checkerboard, not the proposal, that says where the board's edges are.
 * 4. The playing surface is warped to a [CANVAS] canvas with a four-square margin, so crops that reach
 *    outside the board (the occupancy crop, the piece crop's above-margin) have pixels.
 *
 * The board's quad comes back in the photo's pixels, ordered top-left, top-right, bottom-right,
 * bottom-left: what a Board Read reports as fractions of the photo. What comes back is the *grid's* quad
 * rather than the proposal's, which is what makes a proposal bigger than the board harmless.
 *
 * A grid that is not a checkerboard, or whose lines do not account for the edges of the region they run
 * through, is not a board the app will read: it is [BoardSearch.GridNotEstablished], and the owner is
 * offered the Adjust that re-reads the photo inside corners they set (ADR-0016).
 */
internal object BoardGeometry {

    /** Longest side the photo is downscaled to before contours are hunted. */
    const val DETECT_SIZE = 1100

    /** Side of the canvas the grid is refined on. */
    const val REFINE_SIZE = 800

    /**
     * Room around that canvas, in canvas pixels, so a grid can be continued outside the candidate it
     * came from: two cells of a [REFINE_SIZE] board, which is the width of a rail and more.
     */
    const val REFINE_MARGIN = 200

    /** Side of the warped canvas the square crops are read from. */
    const val CANVAS = 1600

    /** One square of the warped canvas, in pixels. */
    const val SQUARE_PX = 100

    /** The margin around the warped board, in squares: room for crops that leave the board. */
    const val MARGIN_SQUARES = 4

    /** Where the playing surface starts in the warped canvas. */
    const val BOARD_ORIGIN = MARGIN_SQUARES * SQUARE_PX

    /**
     * How strongly the 64 cells must alternate light and dark before this is called a chessboard.
     *
     * The spike measured 0.18–0.33 on its six fixture boards and 0.02–0.08 on the sixteen photographs
     * of other things its detector rejected, so the gap between "a board is there" and "something else
     * is" is wide; this floor sits inside it with room on both sides. It is the whole of the test that
     * a photo contains a board at all, and the same number is the test that a grid was established.
     */
    const val MIN_CHECKER_CONTRAST = 0.12

    /**
     * How much of its own region's edge energy a grid's lines must account for before it is believed.
     *
     * Measured, like [MIN_CHECKER_CONTRAST], and set to sit between the two cases the app has to tell
     * apart. The six fixture photographs are boards the pipeline is known to fit — their grids measure
     * 1.52 to 2.82 — and `example_pics/ChessBoard1.jpeg` is a photo whose outline the app cannot place:
     * its best fit stops short of the playing surface and measures 1.18. A floor of 1.35 is therefore
     * below every board the pipeline reads and above the fit it must not hand to the editor, with about a
     * tenth of the measure to spare either way.
     *
     * The two failures are not the same failure and the app says so: [MIN_CHECKER_CONTRAST] failing is a
     * picture with no chessboard in it, and this failing is a chessboard whose squares no grid the
     * pipeline found follows closely enough to be trusted. Both are Unreadable Board to the owner, who is
     * offered the Adjust the difference does not change.
     */
    const val MIN_LINE_TILING = 1.35

    /**
     * Look for a board in [image], a BGR photo.
     *
     * A photo with no board-shaped quadrilateral, or no checkerboard on the one it has, is
     * [BoardSearch.NoBoardFound]. A photo whose board-shaped outline is there but whose eight-by-eight
     * grid never came out of the refinement is [BoardSearch.GridNotEstablished]: the board is there and
     * another photo might read it.
     */
    fun findBoard(image: Mat): BoardSearch {
        val gray = Mat()
        Imgproc.cvtColor(image, gray, Imgproc.COLOR_BGR2GRAY)
        try {
            return findBoardInGray(gray)
        } finally {
            gray.release()
        }
    }

    private fun findBoardInGray(gray: Mat): BoardSearch {
        val height = gray.rows()
        val width = gray.cols()
        val scale = DETECT_SIZE.toDouble() / maxOf(height, width)
        val small = if (scale < 1.0) {
            Mat().also { downscaled ->
                Imgproc.resize(
                    gray,
                    downscaled,
                    Size((width * scale).toInt().toDouble(), (height * scale).toInt().toDouble()),
                    0.0,
                    0.0,
                    Imgproc.INTER_AREA,
                )
            }
        } else {
            gray
        }

        try {
            // A board-shaped quadrilateral has to cover 5% of the photo before it is a candidate at
            // all. A photo with none of them has no board in it: there is nothing to retake.
            val proposals = proposals(small)
            if (proposals.isEmpty()) return BoardSearch.NoBoardFound

            // Rank by checker contrast times √area: cheap, and enough to sort the handful of
            // quadrilaterals a photo yields down to the few worth refining. The ranking only decides
            // which proposals are worth the refinement, never which one is the board: a proposal bigger
            // than the board — the photo's frame, or the rail around the squares — earns its place here
            // on area alone, and what it refines to is the grid inside it rather than itself.
            val ranked = proposals
                .map { quad -> quad to checks(small, quad) }
                .sortedByDescending { (_, check) -> check.contrast * sqrt(check.area) }
                .take(REFINED_CANDIDATES)

            var best: Refined? = null
            for ((quad, _) in ranked) {
                val first = refine(small, quad) ?: continue
                val settled = settle(small, first)
                if (best == null || settled.score > best.score) best = settled
            }

            // An outline but no grid the app believes: the board is there and this photo is not a
            // reading of it. That is the retake, not the stop-looking.
            val grid = best ?: return BoardSearch.GridNotEstablished(-1.0, -1.0)
            if (!grid.trusted) return grid.failure()

            val quad = if (scale < 1.0) {
                orderCorners(grid.quad.points.map { Point(it.x / scale, it.y / scale) })
            } else {
                grid.quad
            }
            return BoardSearch.Found(quad = quad, tilt = tilt(grid.quad), contrast = grid.contrast)
        } finally {
            if (small !== gray) small.release()
        }
    }

    /**
     * The board inside [outline], a seed another detector proposed: refined to its grid and checked.
     *
     * This is the corner model's half of the pipeline (ADR-0019). The model places four corners, and
     * those corners are not a Board Read on their own: the same grid search [findBoard] runs still has
     * to land on the squares, and the grid still has to alternate light and dark. A seed that refines to
     * a checkerboard is [BoardSearch.Found] even when its line tiling is below the floor an automatic
     * proposal needs, because the model is the evidence that stopped the fit inside the board; a seed
     * that refines to no checkerboard is [BoardSearch.GridNotEstablished], which is the Recogniser's cue
     * to fall back to the classical search. Nothing here hunts for a different board: the seed decides
     * where the search starts.
     */
    internal fun refineOutline(image: Mat, outline: PixelQuad): BoardSearch {
        val gray = Mat()
        Imgproc.cvtColor(image, gray, Imgproc.COLOR_BGR2GRAY)
        val height = gray.rows()
        val width = gray.cols()
        val scale = DETECT_SIZE.toDouble() / maxOf(height, width)
        val small = if (scale < 1.0) {
            Mat().also { downscaled ->
                Imgproc.resize(
                    gray,
                    downscaled,
                    Size((width * scale).toInt().toDouble(), (height * scale).toInt().toDouble()),
                    0.0,
                    0.0,
                    Imgproc.INTER_AREA,
                )
            }
        } else {
            gray
        }
        try {
            // The seed is scaled with the photo, so the refinement runs at the resolution the classical
            // search uses and its grid is mapped back the same way [findBoard] maps it.
            val seed = if (scale < 1.0) {
                PixelQuad(
                    topLeft = Point(outline.topLeft.x * scale, outline.topLeft.y * scale),
                    topRight = Point(outline.topRight.x * scale, outline.topRight.y * scale),
                    bottomRight = Point(outline.bottomRight.x * scale, outline.bottomRight.y * scale),
                    bottomLeft = Point(outline.bottomLeft.x * scale, outline.bottomLeft.y * scale),
                )
            } else {
                outline
            }
            val first = refine(small, seed) ?: return BoardSearch.GridNotEstablished(-1.0, -1.0)
            val settled = settle(small, first)
            // A seeded outline is believed on the checkerboard alone. The line-tiling measure exists to
            // tell an automatic fit that stopped inside the board from the board itself; when the corner
            // model has already said where the board is, that is the evidence tiling stood in for, and a
            // board whose tiling is low (the owner's pale board, ADR-0016's example) is readable again.
            // What is still not negotiable is that the grid alternates: no chessboard, no Board Read.
            if (!settled.trusted && settled.contrast < MIN_CHECKER_CONTRAST) return settled.failure()
            val quad = if (scale < 1.0) {
                orderCorners(settled.quad.points.map { Point(it.x / scale, it.y / scale) })
            } else {
                settled.quad
            }
            return BoardSearch.Found(quad = quad, tilt = tilt(quad), contrast = settled.contrast)
        } finally {
            if (small !== gray) small.release()
            gray.release()
        }
    }

    /** How the near and far edges of a board differ: `1.0` overhead, lower as the camera tilts. */
    internal fun tilt(quad: PixelQuad): Double {
        val far = distance(quad.topLeft, quad.topRight)
        val near = distance(quad.bottomRight, quad.bottomLeft)
        return if (near == 0.0) 1.0 else far / near
    }

    /**
     * How far above its square a piece is cropped, in squares, from the board's perspective.
     *
     * A piece is a vertical object: at a low camera angle its top projects well above the playing
     * surface, while from directly overhead it sits inside its square. The ratio of the far and near
     * edge lengths of the board is a cheap measure of that angle. The measured endpoints of this rule
     * are the spike's: 1.0 (overhead) gives 0.1 squares, 0.88 gives one square.
     */
    fun aboveMargin(tilt: Double): Double = minOf(1.0, maxOf(0.1, 10.0 * (1.0 - tilt)))

    /** Rectify [image]'s playing surface onto the [CANVAS], with its [MARGIN_SQUARES] margin. */
    fun warpBoard(image: Mat, quad: PixelQuad): Mat {
        val destination = MatOfPoint2f(
            Point(BOARD_ORIGIN.toDouble(), BOARD_ORIGIN.toDouble()),
            Point(BOARD_ORIGIN + 8.0 * SQUARE_PX, BOARD_ORIGIN.toDouble()),
            Point(BOARD_ORIGIN + 8.0 * SQUARE_PX, BOARD_ORIGIN + 8.0 * SQUARE_PX),
            Point(BOARD_ORIGIN.toDouble(), BOARD_ORIGIN + 8.0 * SQUARE_PX),
        )
        val source = quad.toMatOfPoint2f()
        val matrix = Imgproc.getPerspectiveTransform(source, destination)
        val warp = Mat()
        try {
            Imgproc.warpPerspective(image, warp, matrix, Size(CANVAS.toDouble(), CANVAS.toDouble()))
            return warp
        } finally {
            destination.release()
            source.release()
            matrix.release()
        }
    }

    /**
     * The two-by-two squares the occupancy classifier reads, starting half a square before
     * ([row], [col]): chesscog's published crop, which is what the spike measured with.
     */
    fun occupancyCrop(warp: Mat, row: Int, col: Int): Mat = warp.submat(
        maxOf(0, BOARD_ORIGIN + (SQUARE_PX * (row - 0.5)).toInt()),
        minOf(CANVAS, BOARD_ORIGIN + (SQUARE_PX * (row + 1.5)).toInt()),
        maxOf(0, BOARD_ORIGIN + (SQUARE_PX * (col - 0.5)).toInt()),
        minOf(CANVAS, BOARD_ORIGIN + (SQUARE_PX * (col + 1.5)).toInt()),
    )

    /**
     * One square of the warped board, plus the margin a piece needs to be classified from.
     *
     * The crop is the square plus a small side margin, and an above-margin from the board's
     * perspective ([aboveMargin]): from directly overhead the square alone, and at a low angle one
     * square above, enough to capture a far-rank piece's head. The measured comparison against the
     * square-only crop is in the spike's README; it recovers 14–19 pieces on each low-angle shot.
     */
    fun pieceCrop(warp: Mat, row: Int, col: Int, tilt: Double): Mat {
        val above = aboveMargin(tilt)
        val x0 = BOARD_ORIGIN + col * SQUARE_PX
        val y0 = BOARD_ORIGIN + row * SQUARE_PX
        return warp.submat(
            maxOf(0, (y0 - above * SQUARE_PX).toInt()),
            minOf(CANVAS, (y0 + (1 + BELOW_MARGIN) * SQUARE_PX).toInt()),
            maxOf(0, (x0 - SIDE_MARGIN * SQUARE_PX).toInt()),
            minOf(CANVAS, (x0 + (1 + SIDE_MARGIN) * SQUARE_PX).toInt()),
        )
    }

    /** The side margin a piece crop adds, in squares. */
    private const val SIDE_MARGIN = 0.1

    /** The margin a piece crop adds below its square, in squares. */
    private const val BELOW_MARGIN = 0.05

    /** How many of the ranked proposals are refined. */
    private const val REFINED_CANDIDATES = 8

    /** What a fixed eight-by-eight grid over a proposal reads: how it checks, and how big it is. */
    private class Check(val contrast: Double, val area: Double)

    /**
     * A quad the refinement read a grid on, and the two measures that say whether it is the board.
     *
     * [contrast] is how strongly the grid's 64 cells alternate light and dark — that there is a
     * chessboard in here at all. [tiling] is how much of the photo's edge energy falls on the grid's own
     * lines rather than inside its cells: a grid half a square out still alternates, so contrast alone
     * cannot tell a fitted grid from one that merely straddles the squares. Together they are [score],
     * which is how one settled fit is chosen over another.
     */
    private class Refined(val quad: PixelQuad, val grid: Grid, val contrast: Double, val tiling: Double) {

        val score: Double get() = contrast * tiling

        /** A grid the app will read a board from: a checkerboard, on its own lines. */
        val trusted: Boolean get() = contrast >= MIN_CHECKER_CONTRAST && tiling >= MIN_LINE_TILING

        /** This fit as the search's answer when it is not trusted: the board's outline, its grid lost. */
        fun failure(): BoardSearch.GridNotEstablished = BoardSearch.GridNotEstablished(contrast, tiling)
    }

    /** Quadrilaterals in [gray] that could be a board: big, convex and not degenerate. */
    private fun proposals(gray: Mat): List<PixelQuad> {
        val width = gray.cols()
        val height = gray.rows()
        val blur = Mat()
        Imgproc.GaussianBlur(gray, blur, Size(5.0, 5.0), 0.0)

        val masks = mutableListOf<Mat>()
        try {
            masks += ADAPTIVE_BLOCK_SIZES.map { block ->
                Mat().also { mask ->
                    Imgproc.adaptiveThreshold(
                        blur,
                        mask,
                        255.0,
                        Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                        Imgproc.THRESH_BINARY_INV,
                        block,
                        4.0,
                    )
                }
            }
            masks += CANNY_PAIRS.map { (low, high) ->
                Mat().also { mask -> Imgproc.Canny(blur, mask, low, high) }
            }

            val found = mutableListOf<PixelQuad>()
            val kernel = Mat.ones(9, 9, CvType.CV_8U)
            try {
                for (mask in masks) {
                    val closed = Mat()
                    try {
                        Imgproc.morphologyEx(mask, closed, Imgproc.MORPH_CLOSE, kernel)
                        val contours = mutableListOf<MatOfPoint>()
                        val hierarchy = Mat()
                        try {
                            Imgproc.findContours(
                                closed,
                                contours,
                                hierarchy,
                                Imgproc.RETR_LIST,
                                Imgproc.CHAIN_APPROX_SIMPLE,
                            )
                            for (contour in contours) {
                                if (Imgproc.contourArea(contour) < MIN_BOARD_AREA * width * height) continue
                                val quad = quadOf(contour) ?: continue
                                if (!isBoardShaped(quad)) continue
                                if (found.none { allClose(it.points, quad.points) }) found += quad
                            }
                        } finally {
                            contours.forEach { it.release() }
                            hierarchy.release()
                        }
                    } finally {
                        closed.release()
                    }
                }
            } finally {
                kernel.release()
            }
            return found
        } finally {
            blur.release()
            masks.forEach { it.release() }
        }
    }

    /** [contour] as a board-shaped quad: its four-corner approximation, or its minimum-area box. */
    private fun quadOf(contour: MatOfPoint): PixelQuad? {
        val curve = MatOfPoint2f(*contour.toArray())
        try {
            val perimeter = Imgproc.arcLength(curve, true)
            for (epsilon in APPROX_EPSILONS) {
                val approx = MatOfPoint2f()
                try {
                    Imgproc.approxPolyDP(curve, approx, epsilon * perimeter, true)
                    if (approx.total() == 4L) return orderCorners(approx.toList())
                } finally {
                    approx.release()
                }
            }
            return orderCorners(cornersOf(Imgproc.minAreaRect(curve)))
        } finally {
            curve.release()
        }
    }

    /**
     * The four corners of [rect], as OpenCV's `boxPoints` computes them.
     *
     * Spelled out rather than called: `boxPoints` writes into an output Mat the Java bindings leave
     * empty, and the four-point box of a minimum-area rectangle is four lines of trigonometry.
     */
    private fun cornersOf(rect: RotatedRect): List<Point> {
        val angle = Math.toRadians(rect.angle)
        val a = kotlin.math.sin(angle) * 0.5
        val b = kotlin.math.cos(angle) * 0.5
        val width = rect.size.width
        val height = rect.size.height
        val centre = rect.center
        val topLeft = Point(centre.x - a * height - b * width, centre.y + b * height - a * width)
        val topRight = Point(centre.x + a * height - b * width, centre.y - b * height - a * width)
        return listOf(
            topLeft,
            topRight,
            Point(2 * centre.x - topLeft.x, 2 * centre.y - topLeft.y),
            Point(2 * centre.x - topRight.x, 2 * centre.y - topRight.y),
        )
    }

    /** A quad is board-shaped when it is convex and no two of its corners nearly coincide. */
    private fun isBoardShaped(quad: PixelQuad): Boolean {
        val contour = MatOfPoint(*quad.points.toTypedArray())
        try {
            if (!Imgproc.isContourConvex(contour)) return false
        } finally {
            contour.release()
        }
        val points = quad.points
        for (i in points.indices) {
            for (j in i + 1 until points.size) {
                if (distance(points[i], points[j]) < MIN_CORNER_SEPARATION) return false
            }
        }
        return true
    }

    /** Checker contrast at a fixed eight-by-eight grid, and how much of the photo the quad covers. */
    private fun checks(gray: Mat, quad: PixelQuad): Check {
        val warp = warpGray(gray, quad, REFINE_SIZE)
        try {
            val integral = integralOf(warp)
            val step = REFINE_SIZE / 8.0
            val contrast = checkerContrast(integral, 0.0, 0.0, step, step)
            return Check(contrast, abs(contourArea(quad)) / (gray.rows() * gray.cols()).toDouble())
        } finally {
            warp.release()
        }
    }

    /**
     * Refine [quad] so the nine grid lines sit on square boundaries, and pin the grid phase.
     *
     * The line fit can lock onto piece bases, or onto the rail around the squares, instead of onto the
     * square boundaries, and a one-square shift cannot be seen in the checker pattern at all. So the
     * fitted grid is not trusted as it came: both half-square phases, a whole cell either way of the
     * fitted offset and a fifth either way of its fitted spacing are searched, coarsely and then finely,
     * and the grid the checkerboard best agrees with wins. A grid fitted inside the board is then pushed
     * out one cell at a time for as long as the squares beyond it continue the pattern
     * ([continuedOutward]).
     *
     * The search runs on a canvas with [margin] pixels of the photo around the candidate, so a candidate
     * inset from the board can grow out to it rather than being clipped at its own edges.
     */
    private fun refine(gray: Mat, quad: PixelQuad, margin: Int = 0, seed: Grid? = null): Refined? {
        val size = REFINE_SIZE
        val canvas = size + 2 * margin
        val warp = warpGray(gray, quad, size, margin)
        try {
            val gradientIntegral: Integral
            val gx = Mat()
            val gy = Mat()
            try {
                Imgproc.Sobel(warp, gx, CvType.CV_32F, 1, 0, 3)
                Imgproc.Sobel(warp, gy, CvType.CV_32F, 0, 1, 3)
                gradientIntegral = integralOf(gradientOf(gx, gy))
                val fitted = seed ?: run {
                    val (ox, sx) = fitLines(columnEdges(gx), canvas)
                    val (oy, sy) = fitLines(rowEdges(gy), canvas)
                    Grid(ox, oy, sx, sy)
                }

                val integral = integralOf(warp)
                val wide = if (seed == null) {
                    searchGrid(integral, searchGrid(integral, fitted, canvas, COARSE_STEPS), canvas, FINE_STEPS)
                } else {
                    searchGrid(integral, fitted, canvas, FINE_STEPS)
                }
                // The passes search on the checker alone, which a grid half a cell out reads as strongly
                // as the right one; placing the grid last, and keeping whichever of the two the board
                // agrees with when the lines are counted too, is what stops the finer pass from walking
                // off a grid the checker was happy with.
                val placed = searchGrid(integral, wide, canvas, PLACING_STEPS)
                val grid = continuedOutward(integral, bestOf(integral, gradientIntegral, canvas, wide, placed), canvas)

                val refinedQuad = mapBackToPhoto(quad, grid, size, margin) ?: return null
                return Refined(
                    quad = refinedQuad,
                    grid = grid,
                    contrast = checkerContrast(integral, grid.ox, grid.oy, grid.sx, grid.sy),
                    tiling = tilingScore(gradientIntegral, grid, canvas),
                )
            } finally {
                gx.release()
                gy.release()
            }
        } finally {
            warp.release()
        }
    }

    /** Whichever of [fits] the board agrees with most, on its checker and on its lines together. */
    private fun bestOf(integral: Integral, gradients: Integral, canvas: Int, vararg fits: Grid): Grid =
        fits.maxBy { grid ->
            checkerContrast(integral, grid.ox, grid.oy, grid.sx, grid.sy) * tilingScore(gradients, grid, canvas)
        }

    /**
     * [first] read again with room around it, and the better of the two fits.
     *
     * Room around a fit is what lets a grid that stopped short of the board be continued outwards onto it,
     * and the second reading starts from the grid the first one found rather than from the lines again: a
     * second free fit of the lines is free to land on a grid that checks more strongly than the board's own
     * without being the board, which on the fixtures is what it did. Seeded, the second reading can only
     * improve the fit it was given, and if it does not, the first fit stands.
     */
    private fun settle(gray: Mat, first: Refined): Refined {
        val seed = first.grid.shiftedBy(REFINE_MARGIN)
        if (!onCanvas(seed, REFINE_SIZE + 2 * REFINE_MARGIN)) return first
        val settled = refine(gray, first.quad, REFINE_MARGIN, seed) ?: return first
        return if (settled.score > first.score) settled else first
    }

    /**
     * Where a grid sits on the warped canvas: the corner of its first cell, and how big its cells are.
     *
     * The grid is eight cells each way from ([ox], [oy]), so its own nine lines fall at `ox + i * sx` and
     * `oy + i * sy` for `i` in `0..8`, and its far corner is one whole cell beyond its last line.
     */
    private data class Grid(val ox: Double, val oy: Double, val sx: Double, val sy: Double) {

        /**
         * This grid on a canvas with [margin] more of the photo around it.
         *
         * The margin warp puts the same photo quad at the same scale, [margin] pixels in from each edge, so
         * a grid found on one canvas is this grid moved [margin] pixels the other way on the other.
         */
        fun shiftedBy(margin: Int): Grid = Grid(ox + margin, oy + margin, sx, sy)
    }

    /**
     * One pass of the grid search: how far it moves the grid, and how far it rescales it.
     *
     * [offsets] is how many steps each way from the fitted grid's own origin the pass looks, and each step
     * is [offsetsEachWay] of a cell divided by [offsets] — so a pass states the reach it needs in cells and
     * the resolution it can afford. [spacings] are the multiples of the fitted spacing it tries, on each
     * axis separately, since a candidate that is not the board usually needs more on one axis than the
     * other.
     */
    private class Steps(val offsets: Int, val offsetsEachWay: Double, val spacings: DoubleArray)

    /**
     * The grid near [fitted] that the checkerboard agrees with most, in one pass of [steps].
     *
     * The fitted grid's own two half-square phases are tried as well as its position and size: a shift of
     * half a square is invisible to the checker pattern, so a grid that is one square out is not a worse
     * reading of the pattern than the right one and only a search of both can tell them apart. A grid
     * that leaves the canvas is not a grid on this photo and is skipped.
     */
    private fun searchGrid(integral: Integral, fitted: Grid, canvas: Int, steps: Steps): Grid {
        var best = fitted
        var bestContrast = checkerContrast(integral, fitted.ox, fitted.oy, fitted.sx, fitted.sy)
        val stride = 1.0 / steps.offsets
        for (scaleX in steps.spacings) {
            for (scaleY in steps.spacings) {
                val sx = fitted.sx * scaleX
                val sy = fitted.sy * scaleY
                for (phaseX in 0..1) {
                    for (phaseY in 0..1) {
                        for (dx in -steps.offsets..steps.offsets) {
                            for (dy in -steps.offsets..steps.offsets) {
                                val ox = fitted.ox + phaseX * sx / 2.0 + dx * stride * steps.offsetsEachWay * sx
                                val oy = fitted.oy + phaseY * sy / 2.0 + dy * stride * steps.offsetsEachWay * sy
                                if (!onCanvas(Grid(ox, oy, sx, sy), canvas)) continue
                                val contrast = checkerContrast(integral, ox, oy, sx, sy)
                                if (contrast > bestContrast) {
                                    bestContrast = contrast
                                    best = Grid(ox, oy, sx, sy)
                                }
                            }
                        }
                    }
                }
            }
        }
        return best
    }

    /** Whether all four of a grid's corners are on a canvas [canvas] pixels square. */
    private fun onCanvas(grid: Grid, canvas: Int): Boolean =
        grid.ox >= 0.0 && grid.oy >= 0.0 && grid.ox + 8 * grid.sx <= canvas - 1 && grid.oy + 8 * grid.sy <= canvas - 1

    /** Which way out from a grid a ring of cells lies: the column or the row beyond its own. */
    private enum class CellSide { LEFT, RIGHT, TOP, BOTTOM }

    /** One cell of a ring around a grid: the checker [parity] it should carry, and its [mean] brightness. */
    private class RingCell(val parity: Int, val mean: Double)

    /**
     * [grid] pushed out one cell at a time, on whichever sides the checkerboard carries on into.
     *
     * A fit can stop inside the board — an outline proposed on the squares inside a rail, or a grid that
     * locked onto the pieces' bases a rank in — and the squares' own colours are what says so: the ring of
     * eight cells just outside a grid continues the light-and-dark pattern exactly when the grid was a
     * cell short, and does not when the grid has properly landed on the board. Each side moves at most
     * [EXPANSION_CELLS] cells, and only while the moved grid is at least as good a checkerboard as the one
     * before it, so a fit that is already right has nothing to gain from growing.
     */
    private fun continuedOutward(integral: Integral, grid: Grid, canvas: Int): Grid {
        var current = grid
        repeat(EXPANSION_CELLS) {
            var grew = false
            // One side at a time, each judged against the grid as it stands, so a grid that grows on two
            // opposite sides tests the second ring against the first one it took.
            for (side in CellSide.entries) {
                val out = movedOut(current, side, canvas) ?: continue
                if (!ringContinues(integral, current, side)) continue
                val before = checkerContrast(integral, current.ox, current.oy, current.sx, current.sy)
                val after = checkerContrast(integral, out.ox, out.oy, out.sx, out.sy)
                if (after < before) continue
                current = out
                grew = true
            }
            if (!grew) return current
        }
        return current
    }

    /** [grid] moved one whole cell out on [side], or null when that would leave the canvas. */
    private fun movedOut(grid: Grid, side: CellSide, canvas: Int): Grid? {
        val moved = when (side) {
            CellSide.LEFT -> grid.copy(ox = grid.ox - grid.sx)
            CellSide.RIGHT -> grid.copy(ox = grid.ox + grid.sx)
            CellSide.TOP -> grid.copy(oy = grid.oy - grid.sy)
            CellSide.BOTTOM -> grid.copy(oy = grid.oy + grid.sy)
        }
        return if (onCanvas(moved, canvas)) moved else null
    }

    /**
     * Whether the eight cells just outside [grid] on [side] continue its checkerboard.
     *
     * The ring's cells are one row or column beyond the grid, so each of them should carry the colour the
     * cell it touches does not: the grid's own 64 cells say which of the two colours is the light one and
     * how bright each is, and a ring cell is on the side it should be when it is brighter than the
     * midpoint if it has the light parity and darker if it has the other one.
     */
    private fun ringContinues(integral: Integral, grid: Grid, side: CellSide): Boolean {
        val classes = cellClasses(integral, grid)
        val midpoint = (classes.light.mean + classes.dark.mean) / 2.0
        val agreed = (0..7).count { index ->
            val column = when (side) {
                CellSide.LEFT -> -1
                CellSide.RIGHT -> 8
                else -> index
            }
            val row = when (side) {
                CellSide.TOP -> -1
                CellSide.BOTTOM -> 8
                else -> index
            }
            val mean = cellMean(integral, grid.ox + column * grid.sx, grid.oy + row * grid.sy, grid)
            (mean > midpoint) == (parity(column, row) == classes.light.parity)
        }
        return agreed >= RING_AGREEMENTS
    }

    /** The grid's light cell colour and its dark one, with the parity each of them carries. */
    private class Classes(val light: CellClass, val dark: CellClass)

    /** One of the two colours a checkerboard banks on: the [parity] that has it, and its [mean]. */
    private class CellClass(val parity: Int, val mean: Double)

    /** The mean brightness of a grid's even-parity cells and of its odd-parity ones, light one first. */
    private fun cellClasses(integral: Integral, grid: Grid): Classes {
        var evenTotal = 0.0
        var oddTotal = 0.0
        for (row in 0..7) {
            for (column in 0..7) {
                val mean = cellMean(integral, grid.ox + column * grid.sx, grid.oy + row * grid.sy, grid)
                if (parity(column, row) > 0) evenTotal += mean else oddTotal += mean
            }
        }
        val even = CellClass(parity = 1, mean = evenTotal / 32.0)
        val odd = CellClass(parity = -1, mean = oddTotal / 32.0)
        return if (even.mean >= odd.mean) Classes(light = even, dark = odd) else Classes(light = odd, dark = even)
    }

    /**
     * The checker parity of the cell at [column], [row] of a grid: the two colours alternate, so the cell
     * one column or row beyond an edge has the other one's parity.
     */
    private fun parity(column: Int, row: Int): Int = if ((column + row) % 2 == 0) 1 else -1

    /** The mean brightness of the cell that [grid] would have at ([ox], [oy]) if it sat there. */
    private fun cellMean(integral: Integral, ox: Double, oy: Double, grid: Grid): Double {
        val left = numpyRound(ox).coerceIn(0, integral.width - 1)
        val right = numpyRound(ox + grid.sx).coerceIn(0, integral.width - 1)
        val top = numpyRound(oy).coerceIn(0, integral.height - 1)
        val bottom = numpyRound(oy + grid.sy).coerceIn(0, integral.height - 1)
        val area = maxOf(1, (right - left) * (bottom - top))
        return (
            integral.at(bottom, right) - integral.at(top, right) -
                integral.at(bottom, left) + integral.at(top, left)
            ) / area
    }

    /** |∂/∂x| + |∂/∂y| of the warped board: where the photo has an edge, in 8-bit levels. */
    private fun gradientOf(gx: Mat, gy: Mat): Mat {
        val gxAbs = Mat()
        val gyAbs = Mat()
        try {
            Core.convertScaleAbs(gx, gxAbs)
            Core.convertScaleAbs(gy, gyAbs)
            return Mat().also { Core.add(gxAbs, gyAbs, it) }
        } finally {
            gxAbs.release()
            gyAbs.release()
        }
    }

    /**
     * The grid the refinement found, in the photo's pixels.
     *
     * The grid is expressed on the warped canvas, so it goes back through the same perspective the
     * warp applied: the canvas-to-photo homography is the warp's, with its corners the other way round.
     */
    private fun mapBackToPhoto(
        quad: PixelQuad,
        grid: Grid,
        size: Int,
        margin: Int = 0,
    ): PixelQuad? {
        val canvas = MatOfPoint2f(
            Point(margin.toDouble(), margin.toDouble()),
            Point((margin + size - 1).toDouble(), margin.toDouble()),
            Point((margin + size - 1).toDouble(), (margin + size - 1).toDouble()),
            Point(margin.toDouble(), (margin + size - 1).toDouble()),
        )
        val photo = quad.toMatOfPoint2f()
        val canvasToPhoto = Imgproc.getPerspectiveTransform(canvas, photo)
        val corners = Mat(4, 1, CvType.CV_32FC2)
        val back = Mat(4, 1, CvType.CV_32FC2)
        try {
            corners.put(0, 0, floatArrayOf(grid.ox.toFloat(), grid.oy.toFloat()))
            corners.put(1, 0, floatArrayOf((grid.ox + 8 * grid.sx).toFloat(), grid.oy.toFloat()))
            corners.put(2, 0, floatArrayOf((grid.ox + 8 * grid.sx).toFloat(), (grid.oy + 8 * grid.sy).toFloat()))
            corners.put(3, 0, floatArrayOf(grid.ox.toFloat(), (grid.oy + 8 * grid.sy).toFloat()))
            Core.perspectiveTransform(corners, back, canvasToPhoto)
            val coordinates = FloatArray(8)
            back.get(0, 0, coordinates)
            val points = (0 until 4).map { index ->
                Point(coordinates[2 * index].toDouble(), coordinates[2 * index + 1].toDouble())
            }
            if (points.any { !it.x.isFinite() || !it.y.isFinite() }) return null
            return orderCorners(points)
        } finally {
            canvas.release()
            photo.release()
            canvasToPhoto.release()
            corners.release()
            back.release()
        }
    }

    /**
     * Fit nine equally spaced lines to a one-dimensional edge profile: (offset, spacing).
     *
     * The spacing is searched from [MIN_LINE_SPACING] rather than from the canvas's own eighth, because a
     * candidate is often not the board: an outline proposed on the rail around the squares, or on the
     * photo's frame, is one to three squares bigger all round, which makes its cells that much narrower
     * on the canvas. The floor is what those narrower cells need; above the canvas's own eighth the
     * search is unchanged, and the peaks of the profile decide either way.
     */
    private fun fitLines(profile: DoubleArray, size: Int): Pair<Double, Double> {
        val highest = profile.max()
        val normalised = DoubleArray(profile.size) { profile[it] / (highest + 1e-9) }
        var bestScore = -1.0
        var bestOffset = 0.0
        var bestSpacing = size / 8.0
        var spacing = MIN_LINE_SPACING
        while (spacing < MAX_LINE_SPACING) {
            val span = 8 * spacing
            var offset = 0.0
            while (offset < size - span) {
                var score = 0.0
                for (k in 0..8) {
                    val line = numpyRound(offset + k * spacing)
                    val from = maxOf(0, line - 1)
                    val to = minOf(normalised.size, line + 2)
                    var peak = Double.NEGATIVE_INFINITY
                    for (index in from until to) if (normalised[index] > peak) peak = normalised[index]
                    score += peak
                }
                if (score > bestScore) {
                    bestScore = score
                    bestOffset = offset
                    bestSpacing = spacing
                }
                offset += 1.0
            }
            spacing += 0.5
        }
        return bestOffset to bestSpacing
    }

    /** The sum of a Sobel response across each column: where the vertical grid lines are. */
    private fun columnEdges(edges: Mat): DoubleArray {
        val values = floats(edges)
        val width = edges.cols()
        val height = edges.rows()
        return DoubleArray(width) { column ->
            var total = 0.0
            for (row in 0 until height) total += abs(values[row * width + column].toDouble())
            total
        }
    }

    /** The sum of a Sobel response across each row: where the horizontal grid lines are. */
    private fun rowEdges(edges: Mat): DoubleArray {
        val values = floats(edges)
        val width = edges.cols()
        return DoubleArray(edges.rows()) { row ->
            var total = 0.0
            for (column in 0 until width) total += abs(values[row * width + column].toDouble())
            total
        }
    }

    private fun floats(mat: Mat): FloatArray {
        val values = FloatArray(mat.rows() * mat.cols() * mat.channels())
        mat.get(0, 0, values)
        return values
    }

    /**
     * How much of a grid's own region's edge energy its lines account for, per unit of area they cover.
     *
     * The checker contrast cannot tell a fitted grid from one that straddles the squares: both alternate.
     * Where the edges are can. A grid on the squares has every square boundary under one of its nine lines
     * each way, so nearly all of the region's edge energy falls within [TILING_BAND] pixels of a line; a
     * grid half a cell out has those boundaries running through the middle of its cells instead, and the
     * energy is spread over the region. The measure is the share of the energy on the lines over the share
     * of the area the lines cover: `1.0` is edge energy spread evenly over the region — a grid that could
     * be anywhere — and a grid properly on a board's squares sits well above it.
     */
    private fun tilingScore(integral: Integral, grid: Grid, canvas: Int): Double {
        val xs = IntArray(9) { numpyRound(grid.ox + it * grid.sx).coerceIn(0, canvas - 1) }
        val ys = IntArray(9) { numpyRound(grid.oy + it * grid.sy).coerceIn(0, canvas - 1) }
        val left = xs.first()
        val right = xs.last()
        val top = ys.first()
        val bottom = ys.last()
        val width = (right - left).toDouble()
        val height = (bottom - top).toDouble()
        if (width <= 0.0 || height <= 0.0) return 0.0

        val band = 2 * TILING_BAND + 1
        var onLines = 0.0
        for (x in xs) onLines += bandSum(integral, x - TILING_BAND, x + TILING_BAND + 1, top, bottom + 1)
        for (y in ys) onLines += bandSum(integral, left, right + 1, y - TILING_BAND, y + TILING_BAND + 1)
        val total = bandSum(integral, left, right + 1, top, bottom + 1)
        if (total <= 0.0) return 0.0

        val covered = minOf(1.0, band * (height * 9 + width * 9) / (width * height))
        return onLines / total / covered
    }

    /** The sum of an [integral] over a rectangle, clamped to the canvas it holds. */
    private fun bandSum(integral: Integral, left: Int, right: Int, top: Int, bottom: Int): Double {
        val l = left.coerceIn(0, integral.width - 1)
        val r = right.coerceIn(0, integral.width - 1)
        val t = top.coerceIn(0, integral.height - 1)
        val b = bottom.coerceIn(0, integral.height - 1)
        if (r <= l || b <= t) return 0.0
        return integral.at(b, r) - integral.at(t, r) - integral.at(b, l) + integral.at(t, l)
    }

    /**
     * How strongly the 64 cells of a grid alternate light and dark, from [integral]'s summed-area
     * table: four lookups per cell, which is what lets the phase search afford thousands of grids.
     */
    private fun checkerContrast(integral: Integral, ox: Double, oy: Double, sx: Double, sy: Double): Double {
        val xs = IntArray(9) { index -> numpyRound(ox + index * sx).coerceIn(0, integral.width - 1) }
        val ys = IntArray(9) { index -> numpyRound(oy + index * sy).coerceIn(0, integral.height - 1) }
        var signed = 0.0
        var total = 0.0
        for (row in 0..7) {
            for (col in 0..7) {
                val left = xs[col]
                val right = xs[col + 1]
                val top = ys[row]
                val bottom = ys[row + 1]
                val area = maxOf(1, (right - left) * (bottom - top))
                val mean = (
                    integral.at(bottom, right) - integral.at(top, right) -
                        integral.at(bottom, left) + integral.at(top, left)
                    ) / area
                val sign = if ((row + col) % 2 == 0) 1 else -1
                signed += sign * mean
                total += mean
            }
        }
        return abs(signed / 64.0) / (total / 64.0 + 1e-6)
    }

    /** The summed-area table of [gray], flattened so the phase search indexes it without JNI calls. */
    private fun integralOf(gray: Mat): Integral {
        val sum = Mat()
        try {
            Imgproc.integral(gray, sum, CvType.CV_64F)
            val width = sum.cols()
            val height = sum.rows()
            val values = DoubleArray(width * height)
            sum.get(0, 0, values)
            return Integral(values, width, height)
        } finally {
            sum.release()
        }
    }

    /** A summed-area table of a warped board, flattened row by row. */
    private class Integral(private val values: DoubleArray, val width: Int, val height: Int) {
        fun at(row: Int, col: Int): Double = values[row * width + col]
    }

    /**
     * [quad]'s own square warped to [size] pixels, on a canvas with [margin] of the photo around it.
     *
     * The margin is what lets the grid be continued outwards: the candidate still lands on the square
     * between ([margin], [margin]) and ([margin] + [size], [margin] + [size]), and the photo's own pixels
     * around it are there for a grid that turns out to be bigger than the candidate.
     */
    private fun warpGray(gray: Mat, quad: PixelQuad, size: Int, margin: Int = 0): Mat {
        val total = size + 2 * margin
        val destination = MatOfPoint2f(
            Point(margin.toDouble(), margin.toDouble()),
            Point((margin + size - 1).toDouble(), margin.toDouble()),
            Point((margin + size - 1).toDouble(), (margin + size - 1).toDouble()),
            Point(margin.toDouble(), (margin + size - 1).toDouble()),
        )
        val source = quad.toMatOfPoint2f()
        // Canvas to photo, used backwards: the canvas is bigger than the square the candidate maps to, and
        // sampling the photo through the same perspective is what puts the photo, rather than black,
        // around the candidate — the photo around it is the whole reason the margin is there.
        val matrix = Imgproc.getPerspectiveTransform(destination, source)
        val warp = Mat()
        try {
            Imgproc.warpPerspective(
                gray,
                warp,
                matrix,
                Size(total.toDouble(), total.toDouble()),
                Imgproc.WARP_INVERSE_MAP,
            )
            return warp
        } finally {
            destination.release()
            source.release()
            matrix.release()
        }
    }

    private fun contourArea(quad: PixelQuad): Double {
        val contour = quad.toMatOfPoint2f()
        try {
            return Imgproc.contourArea(contour)
        } finally {
            contour.release()
        }
    }

    private fun distance(a: Point, b: Point): Double = hypot(a.x - b.x, a.y - b.y)

    /** `np.allclose(a, b, atol = 10)`: the same corners, to within ten pixels. */
    private fun allClose(a: List<Point>, b: List<Point>, atol: Double = 10.0): Boolean =
        a.indices.all { index ->
            abs(a[index].x - b[index].x) <= atol + 1e-5 * abs(b[index].x) &&
                abs(a[index].y - b[index].y) <= atol + 1e-5 * abs(b[index].y)
        }

    /** `np.round`: half to even, unlike [Math.round]'s half up. The port matches the prototype. */
    private fun numpyRound(value: Double): Int = Math.rint(value).toInt()

    private val ADAPTIVE_BLOCK_SIZES = listOf(21, 31, 51, 81, 121)
    private val CANNY_PAIRS = listOf(30.0 to 90.0, 60.0 to 180.0)
    private val APPROX_EPSILONS = listOf(0.01, 0.02, 0.03, 0.05, 0.08, 0.12)

    /**
     * The passes of the grid search, each starting from the last one's winner.
     *
     * The first pass covers where the line fit can be wrong: a whole half-cell either way in eighths of a
     * cell, and a tenth either way of the fitted spacing in twentieths, which is the reach a candidate
     * that is a rail's width bigger than the board needs. The second narrows onto the winner at a
     * sixteenth of a cell and a fiftieth. The last pass holds the spacing and places the grid alone, six
     * hundredths of a cell either way in steps of a hundredth — on a [REFINE_SIZE] canvas with a hundred
     * pixels to a cell, that is a grid placed to a pixel.
     */
    private val COARSE_STEPS = Steps(
        offsets = 4,
        offsetsEachWay = 0.5,
        spacings = doubleArrayOf(0.90, 0.925, 0.95, 0.975, 1.0, 1.025, 1.05, 1.075, 1.1),
    )
    private val FINE_STEPS = Steps(
        offsets = 4,
        offsetsEachWay = 0.25,
        spacings = doubleArrayOf(0.96, 0.98, 1.0, 1.02, 1.04),
    )
    private val PLACING_STEPS = Steps(
        offsets = 6,
        offsetsEachWay = 0.06,
        spacings = doubleArrayOf(1.0),
    )

    /**
     * How many cells a fit that is short of the board is allowed to grow, on any one side.
     *
     * A rail around the squares is about a square wide, so one or two cells covers what a grid that had
     * stopped inside the board needs; more than that is not a board's own squares any more.
     */
    private const val EXPANSION_CELLS = 2

    /** How many of a ring's eight cells have to continue the checkerboard before the ring is taken. */
    private const val RING_AGREEMENTS = 7

    /** Half the width of the band a grid line is allowed to account for, in canvas pixels. */
    private const val TILING_BAND = 3

    /**
     * The spacings the nine grid lines are fitted at, in canvas pixels.
     *
     * Measured from the canvas rather than from the board: eight squares of a [REFINE_SIZE] canvas are a
     * hundred pixels each, and a candidate two squares bigger than the board on every side puts its cells
     * at sixty — so the range covers a candidate up to two squares out either way and change.
     */
    private const val MIN_LINE_SPACING = 60.0
    private const val MAX_LINE_SPACING = 130.0

    /** A proposal has to cover this much of the photo to be worth refining: 5%. */
    private const val MIN_BOARD_AREA = 0.05

    /** Two corners closer than this are not four corners. */
    private const val MIN_CORNER_SEPARATION = 8.0
}

/** Four corners in the photo's pixels, ordered the way a [BoardQuad] is: clockwise from the top left. */
internal data class PixelQuad(
    val topLeft: Point,
    val topRight: Point,
    val bottomRight: Point,
    val bottomLeft: Point,
) {

    val points: List<Point> get() = listOf(topLeft, topRight, bottomRight, bottomLeft)

    fun toMatOfPoint2f(): MatOfPoint2f = MatOfPoint2f(topLeft, topRight, bottomRight, bottomLeft)

    /**
     * The same corners as fractions of the photo: what a [BoardQuad] carries, so a Board Read does not
     * depend on the size the photo happened to be decoded at.
     */
    fun asBoardQuad(width: Int, height: Int): BoardQuad = BoardQuad(
        topLeft = photoPoint(topLeft, width, height),
        topRight = photoPoint(topRight, width, height),
        bottomRight = photoPoint(bottomRight, width, height),
        bottomLeft = photoPoint(bottomLeft, width, height),
    )

    private fun photoPoint(point: Point, width: Int, height: Int) = PhotoPoint(
        x = (point.x / width).toFloat(),
        y = (point.y / height).toFloat(),
    )
}

/**
 * The outline the owner set, in the pixels of a [width] by [height] photo: the inverse of
 * [PixelQuad.asBoardQuad], so a read inside it warps exactly the four corners that were adjusted.
 */
internal fun BoardQuad.asPixelQuad(width: Int, height: Int): PixelQuad = PixelQuad(
    topLeft = topLeft.asPoint(width, height),
    topRight = topRight.asPoint(width, height),
    bottomRight = bottomRight.asPoint(width, height),
    bottomLeft = bottomLeft.asPoint(width, height),
)

private fun PhotoPoint.asPoint(width: Int, height: Int): Point = Point(x * width.toDouble(), y * height.toDouble())

/** The perspective of this outline, as [BoardGeometry.tilt] measures it: `1.0` is overhead. */
internal fun PixelQuad.tilt(): Double = BoardGeometry.tilt(this)

/** What looking for a board in a photo came to. */
internal sealed interface BoardSearch {

    /** There is no chessboard in this photo. */
    data object NoBoardFound : BoardSearch

    /**
     * There is a board-shaped outline but no grid on it the app believes: another photo might read it.
     *
     * Both measures of the best fit are reported, so a caller can say which one it failed on: [contrast]
     * under [MIN_CHECKER_CONTRAST] is a picture with no checkerboard the grid could land on, and [tiling]
     * under [MIN_LINE_TILING] is a checkerboard whose lines no grid followed.
     */
    data class GridNotEstablished(val contrast: Double, val tiling: Double) : BoardSearch

    /** The playing surface, in the photo's pixels, and the perspective its grid was refined at. */
    data class Found(val quad: PixelQuad, val tilt: Double, val contrast: Double) : BoardSearch
}

/** The board's four corners, ordered top-left, top-right, bottom-right, bottom-left. */
internal fun orderCorners(points: List<Point>): PixelQuad {
    require(points.size == 4) { "a quad has four corners, had ${points.size}" }
    fun corner(score: (Point) -> Double, largest: Boolean): Point {
        var best = points[0]
        var bestScore = score(best)
        for (point in points.drop(1)) {
            val value = score(point)
            if (if (largest) value > bestScore else value < bestScore) {
                best = point
                bestScore = value
            }
        }
        return best
    }
    return PixelQuad(
        topLeft = corner({ it.x + it.y }, largest = false),
        topRight = corner({ it.y - it.x }, largest = false),
        bottomRight = corner({ it.x + it.y }, largest = true),
        bottomLeft = corner({ it.y - it.x }, largest = true),
    )
}
