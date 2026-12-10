package com.chesssnap.recognition

/**
 * The one seam between the app and however a board is read from a photo (ADR-0005): a [Scan] goes
 * in, a [RecognitionResult] comes out.
 *
 * Nothing above this interface knows about pixels, OpenCV or any model runtime, so the Confirm
 * screen, the editor, Position and the exporters are built and tested against
 * [FakeBoardRecogniser]. The real recognition lands behind this same interface in #7.
 *
 * [recognise] does CPU-bound work and is called off the main thread.
 */
fun interface BoardRecogniser {

    /** Read [scan], and say what was found in it. */
    fun recognise(scan: Scan): RecognitionResult
}
