package com.chesssnap.scan

import com.chesssnap.recognition.BoardQuad
import com.chesssnap.recognition.BoardRecogniser
import com.chesssnap.recognition.Scan
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * The Scan→Confirm path: the photo an owner chose becomes a Recognition result behind the one seam
 * (ADR-0005).
 *
 * This is all the app does between Capture and Confirm — no screen, and nothing above the seam,
 * knows how the board was read. [recogniser] runs on [dispatcher], because reading a board is
 * CPU-bound and must never block the main thread.
 *
 * At most one read is in flight: the screens only start a Scan from Capture or from Confirm's Choose
 * another, and the [ScanState.Reading] state covers both. Should a slower read still finish after a
 * later one, the later Scan wins.
 */
class ScanFlow(
    private val recogniser: BoardRecogniser,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {

    private val current = MutableStateFlow<ScanState>(ScanState.Choosing)

    /** What the screens should be showing. */
    val state: StateFlow<ScanState> = current.asStateFlow()

    /**
     * Read [scan] and show what it produced.
     *
     * With an [outline] the owner has adjusted (ADR-0013), the squares inside it are read instead of a
     * board being looked for; without one, this is the first attempt at a Scan and nothing is assumed
     * about where the board is.
     */
    suspend fun onScan(scan: Scan, outline: BoardQuad? = null) {
        current.value = ScanState.Reading(scan, outline)
        val result = withContext(dispatcher) {
            if (outline == null) recogniser.recognise(scan) else recogniser.recognise(scan, outline)
        }

        // A read that a later Scan overtook must not land: the owner's last choice is the one on screen.
        if (current.value == ScanState.Reading(scan, outline)) {
            current.value = ScanState.Read(scan, result)
        }
    }

    /** The owner wants another go: back to Capture, ready for a new Scan. */
    fun startAgain() {
        current.value = ScanState.Choosing
    }
}
