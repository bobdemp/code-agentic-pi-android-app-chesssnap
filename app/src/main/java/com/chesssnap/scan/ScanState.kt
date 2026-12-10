package com.chesssnap.scan

import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.Scan

/** Where the Scan→Confirm path stands: there is nothing to confirm until a Scan has been read. */
sealed interface ScanState {

    /** No Scan yet: the Capture screen, where the owner chooses a photo. */
    data object Choosing : ScanState

    /** [scan] is being recognised: there is nothing to confirm yet. */
    data class Reading(val scan: Scan) : ScanState

    /** [scan] produced [result]: the Confirm screen shows what was read, or which failure it was. */
    data class Read(val scan: Scan, val result: RecognitionResult) : ScanState
}
