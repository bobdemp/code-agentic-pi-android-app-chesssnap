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
 * The pipeline is the pinned one, unchanged in its arithmetic:
 *
 * 1. The photo is downscaled so its longest side is [DETECT_SIZE]: detection is a contour hunt, and
 *    the extra pixels cost time without changing which quadrilaterals come out.
 * 2. Quadrilaterals are proposed from five adaptive thresholds and two Canny pairs, approximated from
 *    each large contour, and scored by checkerboard contrast times √area.
 * 3. The best few are refined: nine equally spaced grid lines are fitted to the Sobel column and row
 *    profiles, then the grid phase is pinned by maximising the checker contrast over the two
 *    half-square phases and a small offset/spacing window.
 * 4. The playing surface is warped to a [CANVAS] canvas with a four-square margin, so crops that reach
 *    outside the board (the occupancy crop, the piece crop's above-margin) have pixels.
 *
 * The board's quad comes back in the photo's pixels, ordered top-left, top-right, bottom-right,
 * bottom-left: what a Board Read reports as fractions of the photo.
 */
internal object BoardGeometry {

    /** Longest side the photo is downscaled to before contours are hunted. */
    const val DETECT_SIZE = 1100

    /** Side of the canvas the grid is refined on. */
    const val REFINE_SIZE = 800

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
            // quadrilaterals a photo yields down to the few worth refining.
            val ranked = proposals
                .map { quad -> quad to checks(small, quad) }
                .sortedByDescending { (_, check) -> check.contrast * sqrt(check.area) }
                .take(REFINED_CANDIDATES)

            var best: Refined? = null
            for ((quad, _) in ranked) {
                val refined = refine(small, quad) ?: continue
                if (best == null || refined.contrast > best.contrast) best = refined
            }

            // An outline but no grid that checks on it: the board is there and this photo cannot be
            // read. That is the retake, not the stop-looking.
            val grid = best ?: return BoardSearch.GridNotEstablished(-1.0)
            if (grid.contrast < MIN_CHECKER_CONTRAST) return BoardSearch.GridNotEstablished(grid.contrast)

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

    /** A quad the refinement read a grid on, and how strongly that grid checks. */
    private class Refined(val quad: PixelQuad, val contrast: Double)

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
     * The line fit can lock onto piece bases instead of square boundaries, and a one-square shift
     * cannot be seen in the checker pattern, so the two half-square phases and a small window around
     * the fitted grid are searched and the strongest checker wins.
     */
    private fun refine(gray: Mat, quad: PixelQuad): Refined? {
        val size = REFINE_SIZE
        val warp = warpGray(gray, quad, size)
        try {
            val columnProfile: DoubleArray
            val rowProfile: DoubleArray
            val gx = Mat()
            val gy = Mat()
            try {
                Imgproc.Sobel(warp, gx, CvType.CV_32F, 1, 0, 3)
                Imgproc.Sobel(warp, gy, CvType.CV_32F, 0, 1, 3)
                columnProfile = columnEdges(gx)
                rowProfile = rowEdges(gy)
            } finally {
                gx.release()
                gy.release()
            }
            val (ox, sx) = fitLines(columnProfile, size)
            val (oy, sy) = fitLines(rowProfile, size)

            val integral = integralOf(warp)
            var bestContrast = -1.0
            var best = doubleArrayOf(ox, oy, sx, sy)
            for (phaseX in doubleArrayOf(0.0, sx / 2.0)) {
                for (phaseY in doubleArrayOf(0.0, sy / 2.0)) {
                    for (dx in PHASE_OFFSETS) {
                        for (dy in PHASE_OFFSETS) {
                            val cx = ox + phaseX + dx
                            val cy = oy + phaseY + dy
                            for (dsx in spacingWindow(sx)) {
                                for (dsy in spacingWindow(sy)) {
                                    if (cx < 0 || cy < 0 || cx + 8 * dsx > size - 1 || cy + 8 * dsy > size - 1) {
                                        continue
                                    }
                                    val contrast = checkerContrast(integral, cx, cy, dsx, dsy)
                                    if (contrast > bestContrast) {
                                        bestContrast = contrast
                                        best = doubleArrayOf(cx, cy, dsx, dsy)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val refinedQuad = mapBackToPhoto(quad, best[0], best[1], best[2], best[3], size)
                ?: return null
            return Refined(refinedQuad, bestContrast)
        } finally {
            warp.release()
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
        ox: Double,
        oy: Double,
        sx: Double,
        sy: Double,
        size: Int,
    ): PixelQuad? {
        val canvas = MatOfPoint2f(
            Point(0.0, 0.0),
            Point(size - 1.0, 0.0),
            Point(size - 1.0, size - 1.0),
            Point(0.0, size - 1.0),
        )
        val photo = quad.toMatOfPoint2f()
        val canvasToPhoto = Imgproc.getPerspectiveTransform(canvas, photo)
        val grid = Mat(4, 1, CvType.CV_32FC2)
        val back = Mat(4, 1, CvType.CV_32FC2)
        try {
            grid.put(0, 0, floatArrayOf(ox.toFloat(), oy.toFloat()))
            grid.put(1, 0, floatArrayOf((ox + 8 * sx).toFloat(), oy.toFloat()))
            grid.put(2, 0, floatArrayOf((ox + 8 * sx).toFloat(), (oy + 8 * sy).toFloat()))
            grid.put(3, 0, floatArrayOf(ox.toFloat(), (oy + 8 * sy).toFloat()))
            Core.perspectiveTransform(grid, back, canvasToPhoto)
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
            grid.release()
            back.release()
        }
    }

    /** Fit nine equally spaced lines to a one-dimensional edge profile: (offset, spacing). */
    private fun fitLines(profile: DoubleArray, size: Int): Pair<Double, Double> {
        val highest = profile.max()
        val normalised = DoubleArray(profile.size) { profile[it] / (highest + 1e-9) }
        var bestScore = -1.0
        var bestOffset = 0.0
        var bestSpacing = size / 8.0
        var spacing = 80.0
        while (spacing < 120.0) {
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

    private fun warpGray(gray: Mat, quad: PixelQuad, size: Int): Mat {
        val destination = MatOfPoint2f(
            Point(0.0, 0.0),
            Point(size - 1.0, 0.0),
            Point(size - 1.0, size - 1.0),
            Point(0.0, size - 1.0),
        )
        val source = quad.toMatOfPoint2f()
        val matrix = Imgproc.getPerspectiveTransform(source, destination)
        val warp = Mat()
        try {
            Imgproc.warpPerspective(gray, warp, matrix, Size(size.toDouble(), size.toDouble()))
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

    private fun spacingWindow(spacing: Double): DoubleArray =
        doubleArrayOf(spacing - 3.0, spacing - 1.5, spacing, spacing + 1.5, spacing + 3.0)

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
    private val PHASE_OFFSETS = doubleArrayOf(-6.0, -4.0, -2.0, 0.0, 2.0, 4.0, 6.0)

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

    /** There is a board-shaped outline but no grid on it: another photo might read it. */
    data class GridNotEstablished(val contrast: Double) : BoardSearch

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
