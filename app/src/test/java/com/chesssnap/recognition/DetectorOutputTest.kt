package com.chesssnap.recognition

import com.chesssnap.core.Color
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.opencv.core.Point

/**
 * The piece detector's answer, decoded from the graph's own tensors: the pieces it found, where their boxes
 * are, and how sure it is of each.
 *
 * The tensors are scripted, not run: the tagged export is what #67 trained, so what is pinned here is the
 * decoding of an answer — the two outputs found by name, each class scored on its own sigmoid, the
 * background slot dropped, the tuned floor applied, and the graph's normalised centre-format boxes turned
 * into the photo's pixels. The scenario values come from the RF-DETR export's own contract
 * (`rfdetr/export/_runtime/decode.py`): `dets` is `(Q, 4)` normalised `cxcywh`, `labels` is `(Q, C + 1)`
 * raw logits whose last slot is the background, and the classes are independent sigmoids rather than a
 * softmax.
 */
class DetectorOutputTest {

    @Test
    fun `the two answers are found by name, not by the shape they happen to have`() {
        val logitsFirst = decode(logitsFirst = true)
        val boxesFirst = decode(logitsFirst = false)

        assertEquals(boxesFirst, logitsFirst, "the graph's output order is not the decode's business")
        assertEquals(1, logitsFirst.size)
        assertEquals(whitePawn, logitsFirst.single().piece)
        assertEquals(0.5f, logitsFirst.single().score.value, TOLERANCE)
    }

    @Test
    fun `a normalised centre-format box becomes the photo's pixels`() {
        // A 1000×500 photo, and a box a fifth of it across and a tenth down, centred in it.
        val detection = decode(logitsFirst = false).single()

        assertEquals(DetectionBox(centreX = 500f, centreY = 250f, width = 200f, height = 50f), detection.box)
        assertEquals(Point(500.0, 275.0), detection.box.bottomCentre, "the middle of the box's bottom edge")
        assertEquals(Point(400.0, 225.0), detection.box.corners.first(), "the box's top left")
    }

    @Test
    fun `every class is its own sigmoid, and the background slot is never a piece`() {
        // The background scores 0.993 while the white pawn scores 0.5: a softmax over the row would name
        // nothing, and a decode that kept the last slot would answer a piece of no kind.
        val row = quietRow().also {
            it[WHITE_PAWN] = 0f
            it[BACKGROUND] = 5f
        }

        val detections = decode(rows = arrayOf(row))

        assertEquals(1, detections.size)
        assertEquals(whitePawn, detections.single().piece)
        assertEquals(0.5f, detections.single().score.value, TOLERANCE)
    }

    @Test
    fun `a detection at or below the tuned floor is dropped, and none above it is`() {
        // The scripted row's best piece scores exactly 0.5, so the floor decides both ways.
        assertTrue(decode(rows = arrayOf(quietRow())).isEmpty(), "every slot is quiet: nothing clears the floor")
        assertTrue(decode(rows = arrayOf(whitePawnRow()), scoreFloor = 0.5f).isEmpty())
        assertEquals(1, decode(rows = arrayOf(whitePawnRow()), scoreFloor = 0.4f).size)
    }

    @Test
    fun `overlapping boxes are both kept, because the decode does no NMS`() {
        val rows = arrayOf(quietRow().also { it[WHITE_PAWN] = 1f }, quietRow().also { it[WHITE_PAWN] = 0.5f })

        assertEquals(2, decode(rows = rows).size)
    }

    @Test
    fun `one query may clear the floor on two classes`() {
        // Two pieces behind one box is the detector saying it cannot tell them apart, and the placement
        // makes that square Unclear. Decoding it to one class here would hide the doubt.
        val row = quietRow().also {
            it[WHITE_PAWN] = 1f
            it[BLACK_QUEEN] = 0.5f
        }

        val detections = decode(rows = arrayOf(row))

        assertEquals(listOf(whitePawn, blackQueen), detections.map { it.piece })
        assertTrue(detections[0].score.value > detections[1].score.value, "the surest detection comes first")
    }

    @Test
    fun `the twelve slots are the twelve pieces the training layout names`() {
        // Reordering these silently relabels every piece on every board, so each slot is pinned to its piece.
        val expected = listOf(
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

        assertEquals(expected, DetectorClasses.PIECES)
        assertEquals(expected.size, DetectorClasses.BACKGROUND, "the background is the slot after the pieces")
        assertEquals(expected.size + 1, DetectorClasses.COUNT, "one slot more than there are pieces")
    }

    /** The graph's answer to one photo, decoded: [rows] are its class logits, one row per query. */
    private fun decode(
        rows: Array<FloatArray> = arrayOf(whitePawnRow()),
        scoreFloor: Float = 0.4f,
        logitsFirst: Boolean = false,
    ): List<Detection> {
        val boxes = Array(rows.size) { floatArrayOf(0.5f, 0.5f, 0.2f, 0.1f) }
        val outputs = if (logitsFirst) {
            linkedMapOf(LABELS to rows, DETS to boxes)
        } else {
            linkedMapOf(DETS to boxes, LABELS to rows)
        }
        return decodeDetections(outputs, photoWidth = PHOTO_WIDTH, photoHeight = PHOTO_HEIGHT, scoreFloor = scoreFloor)
    }

    /** One query's logits: every slot quiet. */
    private fun quietRow(): FloatArray = FloatArray(CLASSES) { QUIET }

    /** One query that is sure of a white pawn and of nothing else: a score of exactly 0.5. */
    private fun whitePawnRow(): FloatArray = quietRow().also { it[WHITE_PAWN] = 0f }

    private companion object {
        /** How close a score must be to the sigmoid of the logit it came from. */
        const val TOLERANCE = 1e-6f

        /** A logit whose sigmoid is far below any floor these tests use: the slot is saying nothing. */
        const val QUIET = -12f

        /** The photo the dataset's boxes are normalised against. */
        const val PHOTO_WIDTH = 1000f
        const val PHOTO_HEIGHT = 500f

        /** The two output names an exported RF-DETR graph answers with. */
        const val DETS = "dets"
        const val LABELS = "labels"

        /** The class layout, written out rather than read from the code under test. */
        const val CLASSES = 13
        const val WHITE_PAWN = 0
        const val BLACK_QUEEN = 10
        const val BACKGROUND = 12

        val whitePawn = Piece(Color.WHITE, PieceType.PAWN)
        val blackQueen = Piece(Color.BLACK, PieceType.QUEEN)
    }
}
