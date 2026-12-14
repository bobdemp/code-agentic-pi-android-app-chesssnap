package com.chesssnap.recognition

/**
 * The one seam between the app and however a board is read from a photo (ADR-0005): a [Scan] goes
 * in, a [RecognitionResult] comes out.
 *
 * Nothing above this interface knows about pixels, OpenCV or any model runtime, so the Confirm screen,
 * the editor, Position and the exporters are built and tested against [FakeBoardRecogniser], and the
 * real recogniser ([RealBoardRecogniser], ADR-0010) drops in behind the same interface without any of
 * them changing.
 *
 * A Scan can be read two ways. [recognise] looks for the board itself; [recognise] inside an
 * [outline] reads the squares inside four corners the owner has moved (ADR-0013), and is what makes
 * a photo whose board the Recogniser placed wrongly — or never found — readable after all.
 *
 * Reading does CPU-bound work and is called off the main thread.
 */
fun interface BoardRecogniser {

    /** Read [scan], and say what was found in it. */
    fun recognise(scan: Scan): RecognitionResult

    /**
     * Read [scan] inside [outline]: the board's four corners, in the photo, as the owner set them.
     *
     * The Recogniser does not look for a board; it warps exactly this outline and reads the 64 squares
     * in it. An outline that is not four corners going round ([BoardQuad.isUsableOutline]) is an
     * [RecognitionResult.UnreadableBoard], because there is nothing a warp of it could read.
     *
     * A recogniser that has only one way of reading answers exactly as it would without an outline;
     * both of this app's implementations answer the outline.
     */
    fun recognise(scan: Scan, outline: BoardQuad): RecognitionResult = recognise(scan)
}
