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
 * Which path a photographed board and a Digital board take through the implementation is the
 * Recogniser's own business (ADR-0017): both produce a Board Read of the same shape, so nothing above
 * this interface branches on it.
 *
 * Reading does CPU-bound work and is called off the main thread.
 */
interface BoardRecogniser {

    /**
     * Read [scan], and say what was found in it.
     *
     * A board the Recogniser finds but cannot fit an outline to — one whose squares no grid the photo
     * offers follows closely enough to be believed — is [RecognitionResult.UnreadableBoard] rather than a
     * Board Read on an outline the app doubts (ADR-0016). That is what sends its owner to [Scan]'s Adjust.
     */
    fun recognise(scan: Scan): RecognitionResult

    /**
     * Read [scan] inside [outline]: the board's four corners, in the photo, as the owner set them.
     *
     * The Recogniser does not look for a board; it warps exactly this outline and reads the 64 squares
     * in it. An outline that is not four corners going round ([BoardQuad.isUsableOutline]) is an
     * [RecognitionResult.UnreadableBoard], because there is nothing a warp of it could read.
     *
     * Every implementation answers both ways: a recogniser that silently answered the first read when
     * given an outline would show a board the owner did not set.
     */
    fun recognise(scan: Scan, outline: BoardQuad): RecognitionResult
}
