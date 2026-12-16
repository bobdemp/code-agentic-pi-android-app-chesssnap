package com.chesssnap.recognition

import ai.onnxruntime.OnnxValue
import ai.onnxruntime.OrtSession
import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import kotlin.math.exp
import org.opencv.core.Mat
import org.opencv.core.Point

/**
 * The piece detector: one whole-board detector run over the decoded Scan, naming every piece it finds.
 *
 * It sees the photo, not the warped board: the detector was trained on photographs as a camera takes them —
 * at an angle, in the light they were taken in, with pieces leaning over and overlapping one another — and
 * the Outline is still the whole of the geometry's say (#62). One pass answers every piece on the board; there
 * is no separate "is there a piece here?" question that could answer no and hide a piece the detector found,
 * which is the failure the two classifiers the app ships have on a white piece against pale wood.
 *
 * What comes back is a list of scored boxes in the photo's pixels, and nothing about squares: which square a
 * piece stands on is the Outline's business ([DetectionPlacement]), and this class never sees a Board Read.
 *
 * @param model the exported graph, pinned by SHA-256 and copied into the APK by the build.
 * @param scoreFloor the score a detection must beat to be kept. It is the threshold the training run tuned on
 *   its validation split and recorded with the Weights, not a value chosen here: the number belongs to the
 *   model that was measured, and a new export brings its own.
 */
internal class PieceDetector(model: ByteArray, private val scoreFloor: Float) : AutoCloseable {

    private val graph = OnnxGraph(model)
    private val inputHeight: Int
    private val inputWidth: Int

    init {
        require(scoreFloor in 0f..1f) { "a score floor is between 0 and 1, was $scoreFloor" }
        val shape = graph.inputShape
        require(shape.size == INPUT_RANK && shape[0] == 1L && shape[1] == CHANNELS.toLong()) {
            "a detector input is one batch of $CHANNELS channels, was ${shape.contentToString()}"
        }
        require(shape[2] > 0 && shape[3] > 0) {
            "a detector input has a fixed side, was ${shape.contentToString()}"
        }
        inputHeight = shape[2].toInt()
        inputWidth = shape[3].toInt()
    }

    /** Every piece [image] (BGR, the decoded Scan) shows, in the photo's own pixels. */
    fun detect(image: Mat): List<Detection> {
        val pixels = DetectorInput.tensor(image, inputWidth, inputHeight)
        val answers = graph.run(pixels) { result -> answersOf(result) }
        return decodeDetections(answers, image.width().toFloat(), image.height().toFloat(), scoreFloor)
    }

    /** The graph's two answers, each as one row per query, found by the names the export gives them. */
    private fun answersOf(result: OrtSession.Result): Map<String, Array<FloatArray>> =
        listOf(BOXES_OUTPUT, LOGITS_OUTPUT).mapNotNull { name ->
            result.get(name).orElse(null)?.let { name to rowsOf(name, it) }
        }.toMap()

    /** One answer's batch of rows: the exported graph answers one photo at a time. */
    @Suppress("UNCHECKED_CAST")
    private fun rowsOf(name: String, answer: OnnxValue): Array<FloatArray> {
        val batch = answer.value as Array<Array<FloatArray>>
        require(batch.size == 1) { "\"$name\" answered ${batch.size} photos, not one" }
        return batch.single()
    }

    override fun close() {
        graph.close()
    }

    private companion object {
        const val CHANNELS = 3
        const val INPUT_RANK = 4
    }
}

/**
 * The twelve pieces the detector names, and the background slot the training class layout puts after them.
 *
 * The app names the twelve slots here, and the training corpus (#64) and its recipe (#66) have to state the
 * same order: a detector trained with the pieces in another order names every piece wrongly and looks
 * confident while doing it. The order is pinned by [DetectorOutputTest], and it is the order the piece
 * classifier the app ships states too, which keeps the two comparable while both exist.
 */
internal object DetectorClasses {

    /** The twelve pieces, in the order the detector's class slots name them. */
    val PIECES: List<Piece> = listOf(
        Piece(Color.WHITE, PieceType.PAWN),
        Piece(Color.WHITE, PieceType.KNIGHT),
        Piece(Color.WHITE, PieceType.BISHOP),
        Piece(Color.WHITE, PieceType.ROOK),
        Piece(Color.WHITE, PieceType.QUEEN),
        Piece(Color.WHITE, PieceType.KING),
        Piece(Color.BLACK, PieceType.PAWN),
        Piece(Color.BLACK, PieceType.KNIGHT),
        Piece(Color.BLACK, PieceType.BISHOP),
        Piece(Color.BLACK, PieceType.ROOK),
        Piece(Color.BLACK, PieceType.QUEEN),
        Piece(Color.BLACK, PieceType.KING),
    )

    /** The slot after the pieces: no piece, which a detection must never be named. */
    const val BACKGROUND: Int = 12

    /** How many slots a query's logits have: the twelve pieces and the background. */
    const val COUNT: Int = BACKGROUND + 1
}

/**
 * One piece the detector found in the photo: the box it stands in, which piece it is, and how sure the
 * detector is.
 *
 * A detection is not yet a square. The Outline decides which square the piece stands on, which is
 * [DetectionPlacement]'s job, so a detection carries the photo's own pixels and no board vocabulary at all.
 */
internal data class Detection(val box: DetectionBox, val piece: Piece, val score: Confidence)

/**
 * A detection's box in the photo's pixels, as the detector answers it: a centre and a size.
 *
 * The graph answers normalised centre-format boxes, and the decode scales them by the photo's own width and
 * height, so a box is in the same unit as the Outline that will place it. The piece stands at the middle of
 * the box's bottom edge — [bottomCentre] — which is what places a tall piece on the square its base covers
 * rather than on the square its body leans over.
 */
internal data class DetectionBox(
    val centreX: Float,
    val centreY: Float,
    val width: Float,
    val height: Float,
) {

    /** The box's middle, as a point in the photo's pixels. */
    val centre: Point get() = Point(centreX.toDouble(), centreY.toDouble())

    /** The piece's base: the middle of the box's bottom edge, in the photo's pixels. */
    val bottomCentre: Point get() = Point(centreX.toDouble(), centreY + height / 2.0)

    /** The box's four corners, clockwise from its top left, in the photo's pixels. */
    val corners: List<Point>
        get() {
            val left = centreX - width / 2.0
            val right = centreX + width / 2.0
            val top = centreY - height / 2.0
            val bottom = centreY + height / 2.0
            return listOf(Point(left, top), Point(right, top), Point(right, bottom), Point(left, bottom))
        }
}

/**
 * The detections [outputs] state, decoded into the photo's pixels.
 *
 * The two answers are found by the names the exported RF-DETR graph gives them — [BOXES_OUTPUT] for the boxes
 * and [LOGITS_OUTPUT] for the class logits — because their shapes cannot tell them apart in general. The
 * detector allocates one logit slot more than there are classes, so a twelve-class graph answers thirteen
 * values a query and a box is four; a detector trained on three classes would answer four of each, and a
 * decoder that went looking for "the output whose last dimension is four" would have no way to say which
 * four was which. The names are the graph's own, so they are what the decode reads.
 *
 * Each class is scored on its own sigmoid, as the detector is trained: the twelve pieces compete with nothing
 * but the threshold, and the background slot is dropped before any score is looked at. That means a query can
 * clear [scoreFloor] on more than one class, and both detections are kept — that is the detector saying it
 * cannot tell two pieces apart, and [DetectionPlacement] turns it into an Unclear square rather than this
 * function quietly choosing one, which a per-query argmax would do. (RF-DETR's own decoder is the same way
 * round: `PostProcess` flattens the query-by-class score grid and selects the pairs that clear the threshold,
 * rather than one class a query.)
 *
 * There is no NMS. Two boxes for one piece are the detector's own answer, and a box that overlaps another is
 * not proof of a duplicate; the overlapping-box question is the placement's, and it is answered per square.
 *
 * @param outputs the graph's answers by output name, one row per query in each.
 * @param photoWidth the decoded Scan's width in pixels: what the normalised boxes are scaled by.
 * @param photoHeight the decoded Scan's height in pixels.
 * @param scoreFloor the score a detection must beat to be kept: a value tuned on the training run's
 *   validation split and recorded with the Weights, never one this file invents.
 */
internal fun decodeDetections(
    outputs: Map<String, Array<FloatArray>>,
    photoWidth: Float,
    photoHeight: Float,
    scoreFloor: Float,
): List<Detection> {
    val boxes = answer(outputs, BOXES_OUTPUT)
    val logits = answer(outputs, LOGITS_OUTPUT)
    require(boxes.size == logits.size) {
        "the detector answered ${boxes.size} boxes and ${logits.size} class rows: they are one query each"
    }

    val detections = mutableListOf<Detection>()
    for (query in boxes.indices) {
        val box = boxes[query]
        require(box.size == BOX_COORDINATES) {
            "a detector box is $BOX_COORDINATES numbers, was ${box.size}"
        }
        val row = logits[query]
        require(row.size == DetectorClasses.COUNT) {
            "a detector query scores ${DetectorClasses.COUNT} slots, was ${row.size}"
        }
        val detectionBox = DetectionBox(
            centreX = box[0] * photoWidth,
            centreY = box[1] * photoHeight,
            width = box[2] * photoWidth,
            height = box[3] * photoHeight,
        )
        for (slot in DetectorClasses.PIECES.indices) {
            val score = sigmoid(row[slot])
            if (score <= scoreFloor) continue
            detections += Detection(detectionBox, DetectorClasses.PIECES[slot], Confidence(score))
        }
    }
    // The surest first, as RF-DETR's own decoder orders its detections, so the surest box of a square is
    // never hidden behind a weaker one.
    return detections.sortedByDescending { it.score.value }
}

/** The output [name] states, or a failure saying which answers the graph did give. */
private fun answer(outputs: Map<String, Array<FloatArray>>, name: String): Array<FloatArray> =
    requireNotNull(outputs[name]) {
        "the detector answered ${outputs.keys.sorted()}, which has no \"$name\""
    }

/** One logit as the probability the detector's per-class sigmoid makes of it. */
private fun sigmoid(logit: Float): Float = 1f / (1f + exp(-logit))

/**
 * The output names an exported RF-DETR graph answers with: its boxes, and its per-class logits
 * (`rfdetr/export/main.py` names them, and RF-DETR's own decoder matches on them for the same reason).
 */
internal const val BOXES_OUTPUT = "dets"
internal const val LOGITS_OUTPUT = "labels"

/** A normalised box is a centre and a size: four numbers. */
private const val BOX_COORDINATES = 4
