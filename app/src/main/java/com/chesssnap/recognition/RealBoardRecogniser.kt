package com.chesssnap.recognition

import com.chesssnap.core.Square
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.imgcodecs.Imgcodecs

/**
 * The weights the real recogniser loads: three ONNX models, and nothing else.
 *
 * The two classifiers are the pair the spike chose and measured (ADR-0010): zochess's MIT DINOv2-small
 * piece classifier, and chesscog's MIT occupancy classifier exported to ONNX. The corner model is ours,
 * trained by `tools/corner-model/train.py` (ADR-0019). All are committed under
 * `tools/recogniser-spike/models` and pinned by SHA-256 in `model-pins.tsv`, so every build carries them
 * through `syncRecogniserModels`; where they come from, what trained them and the attribution their
 * training data requires are recorded in the Licence notice.
 */
class RecogniserWeights(
    val piece: ByteArray,
    val occupancy: ByteArray,
    val corner: ByteArray = ByteArray(0),
) {

    companion object {

        /** The adopted piece classifier: twelve pieces, int8, 25 MB. */
        const val PIECE_FILE = "zochess-piece-classifier.onnx"

        /** The adopted occupancy classifier: empty or occupied, int8, 11 MB. */
        const val OCCUPANCY_FILE = "occupancy-classifier-int8.onnx"

        /** The trained corner model: four board corners from a photo, 2.3 MB. */
        const val CORNER_FILE = "corner-model.onnx"

        /** The asset directory a build puts all of them in. */
        const val ASSET_DIRECTORY = "models"
    }
}

/**
 * The real recogniser behind the [BoardRecogniser] seam (ADR-0005): the one piece of app code that
 * touches pixels, OpenCV, ONNX Runtime and the model files.
 *
 * It is the pipeline the spike pinned and measured (#6), in the order it pinned it:
 *
 * 1. The trained corner model is consulted first (ADR-0019): when it is sure, its four corners seed
 *    [BoardGeometry.refineOutline], which finds the grid inside them or refuses the checkerboard. If the
 *    model is unsure or that outline is not a board, [BoardGeometry] searches the photo classically. Both
 *    say which way they failed: no board at all, or a board whose grid never came out — or came out
 *    somewhere the checkerboard's own lines do not bear out, which is the doubt ADR-0016 answers as
 *    Unreadable Board.
 * 2. The surface is warped to a square canvas, and the 64 squares are cropped from it twice: the
 *    occupancy crop asks whether a piece stands there, and the piece crop asks which piece it is.
 * 3. Each square becomes a [ReadSquare]: a piece or an empty square, with a [Confidence] that is the
 *    product of the two classifiers' probabilities — how sure the reading is of the whole square, not
 *    just of the label.
 *
 * The same stages read a Scan inside an outline the owner has adjusted (ADR-0013): stage 1 is skipped,
 * and the warp takes the four corners the owner set instead of the ones the contour hunt proposed. The
 * outline is the only part of a read the owner can set before it happens; the classifiers still do the
 * reading, and the result is the same kind of Board Read.
 *
 * A board seen square-on — a Digital board drawn by an app, or a board the camera looked down on from
 * directly above — is read by a second path (ADR-0017): its 64 cells are cut from the picture rather
 * than warped onto a canvas, and no piece is cropped above its square. The choice is made in
 * [readBoard], on the outline alone, so a caller cannot tell which path a Scan took: both produce a
 * Board Read of the same shape.
 *
 * The Orientation is proposed as [Orientation.WHITE_AT_BOTTOM]: a photograph cannot settle which way
 * round the board is (ADR-0002), and Confirm turns the reading when that would put a pawn on a back
 * rank. Nothing here decides anything about a Position.
 */
class RealBoardRecogniser internal constructor(
    weights: RecogniserWeights,
    cornerFinder: CornerFinder? = null,
) : BoardRecogniser, AutoCloseable {

    // The sessions — and the read of the weights — are made on the first board that is read, not when
    // the recogniser is built: a photo with no board, or one whose grid never came out, is answered
    // without a model, and a phone that never takes a photo never pays for one.
    private val pieceSession = lazy { PieceClassifier(weights.piece) }
    private val occupancySession = lazy { OccupancyClassifier(weights.occupancy) }
    private val cornerSession = lazy { cornerFinder ?: CornerModel(weights.corner) }

    private val pieces: PieceClassifier get() = pieceSession.value
    private val occupancy: OccupancyClassifier get() = occupancySession.value
    private val corners: CornerFinder get() = cornerSession.value

    override fun recognise(scan: Scan): RecognitionResult = withImage(scan) { image ->
        // The trained model is consulted first (ADR-0019). Its corners are only believed when it is sure
        // and the grid refinement and the classical trust measures both accept the outline; anything less
        // is the classical search's turn, so the model can cost a Scan time but never a worse read.
        findThroughCorners(image)?.let { found -> return@withImage readBoard(image, found.quad, found.tilt) }

        when (val search = BoardGeometry.findBoard(image)) {
            is BoardSearch.Found -> readBoard(image, search.quad, search.tilt)
            // A photo with nothing board-shaped in it: stop looking for a board in this one.
            BoardSearch.NoBoardFound -> RecognitionResult.NoBoardFound
            // A board-shaped outline without a readable grid: the board is there, this photo is not
            // a reading of it. Confirm says which, in different words, so the owner knows to retake.
            is BoardSearch.GridNotEstablished -> RecognitionResult.UnreadableBoard
        }
    }

    /**
     * The board the corner model proposes, refined and trusted, or null when the model is not sure or
     * its outline does not become a grid the app believes.
     *
     * A model that cannot run — a broken file, a missing native — is the same as a model that is unsure:
     * the classical search answers, which is what keeps the fallback an actual fallback rather than an
     * app that cannot read a photo because its corner model failed to load. A native library that is not
     * there is a [LinkageError] rather than an [Exception], so it is caught here too.
     */
    private fun findThroughCorners(image: Mat): BoardSearch.Found? {
        val prediction = try {
            corners.find(image)
        } catch (failure: Exception) {
            return null
        } catch (failure: LinkageError) {
            return null
        }
        if (!prediction.isSure) return null
        val outline = prediction.quad.asPixelQuad(image.width(), image.height())
        return BoardGeometry.refineOutline(image, outline) as? BoardSearch.Found
    }

    override fun recognise(scan: Scan, outline: BoardQuad): RecognitionResult = withImage(scan) { image ->
        // A crossed or pinched outline is not a board: warping it would read the fold, not the photo.
        if (!outline.isUsableOutline) return@withImage RecognitionResult.UnreadableBoard
        val quad = outline.asPixelQuad(image.width(), image.height())
        readBoard(image, quad, quad.tilt())
    }

    /**
     * [read] on the photo [scan] decodes to, released as soon as it has said what it found.
     *
     * Bytes no decoder can read are not a board anybody can read either: Unreadable Board is the only
     * outcome left, and it sends the owner to retake, which is the useful instruction.
     */
    private inline fun withImage(scan: Scan, read: (Mat) -> RecognitionResult): RecognitionResult {
        val image = decode(scan) ?: return RecognitionResult.UnreadableBoard
        try {
            return read(image)
        } finally {
            image.release()
        }
    }

    /** The photo's bytes as a BGR image, or null when nothing can be decoded from them. */
    private fun decode(scan: Scan): Mat? {
        val bytes = MatOfByte(*scan.image)
        try {
            val image = Imgcodecs.imdecode(bytes, Imgcodecs.IMREAD_COLOR)
            if (image.empty()) {
                image.release()
                return null
            }
            return image
        } finally {
            bytes.release()
        }
    }

    private fun readBoard(image: Mat, quad: PixelQuad, tilt: Double): RecognitionResult {
        // Which way the 64 cells are cut is the whole of the difference between the two paths: a board
        // seen square-on has no perspective to correct and no piece leaning over its square (ADR-0017).
        val crops: BoardCrops = if (quad.isFlatAndUpright()) {
            DigitalBoardCells(image, quad)
        } else {
            WarpedBoardCells(image, quad, tilt)
        }
        try {
            return RecognitionResult.BoardRead(
                quad = quad.asBoardQuad(image.width(), image.height()),
                squares = readSquares(crops),
                orientation = Orientation.WHITE_AT_BOTTOM,
            )
        } finally {
            crops.close()
        }
    }

    /**
     * All 64 squares of the board, read in two stages.
     *
     * Occupancy first, because it is the cheaper crop and eight squares in nine are empty; then one
     * piece classification per occupied square. The spike measured exactly this composition, so the
     * numbers behind [RecognitionResult.BoardRead] are the numbers it reported.
     */
    private fun readSquares(crops: BoardCrops): Map<Square, ReadSquare> {
        val cells = (0..7).flatMap { row -> (0..7).map { col -> Cell(row, col) } }

        val occupiedProbabilities = withCrops(
            cells.map { cell -> crops.occupancyCrop(cell.row, cell.col) },
        ) { occupancy.occupiedProbabilities(it) }

        val occupied = cells.filterIndexed { index, _ -> occupiedProbabilities[index] >= OCCUPIED_FROM }
        val readings = withCrops(occupied.map { cell -> crops.pieceCrop(cell.row, cell.col) }) {
            pieces.read(it)
        }
        val piecesByCell = occupied.zip(readings).toMap()

        return cells.associate { cell ->
            val square = Orientation.WHITE_AT_BOTTOM.squareAt(row = cell.row, col = cell.col)
            val occupiedProbability = occupiedProbabilities[cell.row * 8 + cell.col]
            square to when (val classified = piecesByCell[cell]) {
                null -> ReadSquare(piece = null, confidence = squareConfidence(occupiedProbability, null))
                else -> ReadSquare(
                    piece = classified.piece,
                    confidence = squareConfidence(occupiedProbability, classified.probability),
                )
            }
        }
    }

    /**
     * [classify] over [crops], which are released as soon as it has read them.
     *
     * OpenCV's crops are native memory: the two stages read 96 of them per Scan, and a Scan that leaked
     * them would take the app down on the fifth photo.
     */
    private fun <T> withCrops(crops: List<Mat>, classify: (List<Mat>) -> T): T = try {
        classify(crops)
    } finally {
        crops.forEach { it.release() }
    }

    /** One square of the board as the photo shows it: [row] 0 is the far rank, [col] 0 the left file. */
    private data class Cell(val row: Int, val col: Int)

    override fun close() {
        // Only what was ever built: a recogniser that answered a photo with no board has no sessions.
        if (pieceSession.isInitialized()) pieceSession.value.close()
        if (occupancySession.isInitialized()) occupancySession.value.close()
        if (cornerSession.isInitialized()) (corners as? AutoCloseable)?.close()
    }

    private companion object {
        /**
         * The probability at which the occupancy classifier is taken to have found a piece.
         *
         * A coin flip, as in the spike: the classifier's own answer is `argmax`, and this is the same
         * decision expressed as a probability so that the empty square's [Confidence] means something.
         */
        const val OCCUPIED_FROM = 0.5f
    }
}

/**
 * How sure a reading is of one square, from the two classifiers that read it.
 *
 * An empty square is as sure as the occupancy classifier is that nothing stands there; a piece is as
 * sure as both are — that there is a piece, and that it is this one. The product is the reading of the
 * square as a whole, which is what [UnclearSquares] and Confirm's count are about.
 */
internal fun squareConfidence(occupiedProbability: Float, pieceProbability: Float?): Confidence {
    val confidence = if (pieceProbability == null) {
        1f - occupiedProbability
    } else {
        occupiedProbability * pieceProbability
    }
    return Confidence(confidence.coerceIn(0f, 1f))
}
