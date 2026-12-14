package com.chesssnap.recognition

import java.util.concurrent.CopyOnWriteArrayList

/**
 * The scripted [BoardRecogniser] everything above the seam runs against (ADR-0005).
 *
 * Each Scan is answered with whatever result was scripted, so any screen can be driven down any
 * branch without a model, a runtime or a photo. It is also what the app itself runs on when a build
 * carries no weights (ADR-0010), which is why it scripts a Board Read of the initial position by
 * default rather than refusing everything.
 */
class FakeBoardRecogniser(
    /** What the next Scan reads as. A test sets this to choose the branch it drives. */
    var scripted: RecognitionResult = ScriptedBoard.initialPosition,
    /**
     * What a Scan read inside an outline reads as. A test sets this to the board an adjustment finds,
     * or to a failure.
     */
    var scriptedInsideOutline: RecognitionResult = ScriptedBoard.initialPosition,
) : BoardRecogniser {

    // Reading happens off the main thread, so the Scans arrive from more than one coroutine.
    private val given = CopyOnWriteArrayList<Scan>()
    private val adjusted = CopyOnWriteArrayList<Pair<Scan, BoardQuad>>()

    /** The Scans this recogniser was given, in the order it was given them. */
    val scans: List<Scan> get() = given.toList()

    /** The Scans read inside an outline, with the outline each was read inside, in order. */
    val outlines: List<Pair<Scan, BoardQuad>> get() = adjusted.toList()

    override fun recognise(scan: Scan): RecognitionResult {
        given += scan
        return scripted
    }

    override fun recognise(scan: Scan, outline: BoardQuad): RecognitionResult {
        given += scan
        adjusted += scan to outline
        // A Board Read carries the outline it was read inside, so the overlay shows what the owner set.
        return when (val result = scriptedInsideOutline) {
            is RecognitionResult.BoardRead -> result.copy(quad = outline)
            else -> result
        }
    }
}
