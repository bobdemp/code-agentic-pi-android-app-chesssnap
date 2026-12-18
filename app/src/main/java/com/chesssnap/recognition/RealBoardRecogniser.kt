package com.chesssnap.recognition

import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.imgcodecs.Imgcodecs

/**
 * The weights the real recogniser loads: two ONNX models, and nothing else.
 *
 * The corner model is ours, trained by `tools/corner-model/train.py` (ADR-0019), and the piece detector is
 * ours too, fine-tuned with Apache-2.0 RF-DETR by `tools/detector` (#62). Both are committed under
 * `tools/recogniser-spike/models` and pinned by SHA-256 in `model-pins.tsv`, so every build carries them
 * through `syncRecogniserModels`; where they come from, what trained them and the attribution their
 * training data requires are recorded in the Licence notice.
 */
class RecogniserWeights(
    val corner: ByteArray = ByteArray(0),
    val detector: ByteArray = ByteArray(0),
) {

    companion object {

        /** The trained corner model: four board corners from a photo, 2.3 MB. */
        const val CORNER_FILE = "corner-model.onnx"

        /** The piece detector: every piece on the board from one pass over the photo, int8, 39.8 MB. */
        const val DETECTOR_FILE = "detector-small_int8.onnx"

        /** The asset directory a build puts both of them in. */
        const val ASSET_DIRECTORY = "models"

        /**
         * The score a detection must beat to be kept.
         *
         * The floor the training run tuned on its validation split over the recipe's threshold grid, and
         * recorded with the export (`tools/detector/export.json`); `PieceDetector` is handed it rather
         * than choosing one, so a new export brings its own number with it.
         */
        const val DETECTOR_SCORE_FLOOR = 0.55f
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
 * 2. The whole-board detector ([PieceDetector]) makes one pass over the decoded photo and names every
 *    piece it finds. It sees the photograph, not a warped canvas, because that is how it was trained:
 *    at an angle, in the light the photo was taken in, with pieces leaning over and overlapping one
 *    another. There is no occupancy verdict that could answer no and hide a piece the detector found
 *    (#62).
 * 3. [DetectionPlacement] carries each detection's base through the Outline's homography to the square it
 *    stands on, and the squares no detection landed on are empty. That is the whole of the Board Read:
 *    the Outline is the geometry's say, and the detector is the pieces'.
 *
 * The same stages read a Scan inside an outline the owner has adjusted (ADR-0013): stage 1 is skipped,
 * and the placement takes the four corners the owner set instead of the ones the contour hunt proposed.
 * The outline is the only part of a read the owner can set before it happens, and the result is the same
 * kind of Board Read.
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
    private val detectorSession = lazy { PieceDetector(weights.detector, RecogniserWeights.DETECTOR_SCORE_FLOOR) }
    private val cornerSession = lazy { cornerFinder ?: CornerModel(weights.corner) }

    private val detector: PieceDetector get() = detectorSession.value
    private val corners: CornerFinder get() = cornerSession.value

    override fun recognise(scan: Scan): RecognitionResult = withImage(scan) { image ->
        // The trained model is consulted first (ADR-0019). Its corners are only believed when it is sure
        // and the grid refinement and the classical trust measures both accept the outline; anything less
        // is the classical search's turn, so the model can cost a Scan time but never a worse read.
        findThroughCorners(image)?.let { found -> return@withImage readBoard(image, found.quad) }

        when (val search = BoardGeometry.findBoard(image)) {
            is BoardSearch.Found -> readBoard(image, search.quad)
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
        // A crossed or pinched outline is not a board: no piece can stand on it, and the read would be
        // of the fold rather than of the photo.
        if (!outline.isUsableOutline) return@withImage RecognitionResult.UnreadableBoard
        readBoard(image, outline.asPixelQuad(image.width(), image.height()))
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

    /**
     * All 64 squares of the board [quad] surrounds in the photo [image], read in one detector pass.
     *
     * The detector sees the decoded photo itself and the placement sees only the boxes it answers and the
     * Outline: which square a piece stands on is geometry's question, and nothing about the read depends
     * on whether the board was drawn square-on or photographed at an angle.
     */
    private fun readBoard(image: Mat, quad: PixelQuad): RecognitionResult = RecognitionResult.BoardRead(
        quad = quad.asBoardQuad(image.width(), image.height()),
        squares = DetectionPlacement.place(detector.detect(image), quad),
        orientation = Orientation.WHITE_AT_BOTTOM,
    )

    override fun close() {
        // Only what was ever built: a recogniser that answered a photo with no board has no sessions.
        if (detectorSession.isInitialized()) detectorSession.value.close()
        if (cornerSession.isInitialized()) (corners as? AutoCloseable)?.close()
    }
}
