package com.chesssnap.camera

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.chesssnap.recognition.Scan
import kotlinx.coroutines.flow.StateFlow

/**
 * The camera route to a Scan, and the seam a screen test drives instead of stubbing CameraX or a
 * permission dialog.
 *
 * A photograph taken here joins the same path as one chosen from the gallery: the shutter hands the
 * image bytes to [capture]'s callback, and the Scan→Confirm path reads them behind the one Recogniser
 * seam (ADR-0005). Nothing is written to storage and nothing is uploaded (ADR-0003).
 *
 * [rememberCameraCapture] is the shipped implementation; a test scripts each [CameraState] and hands
 * over a photo. The gallery route is a separate seam ([com.chesssnap.ui.GalleryPicker]) because it
 * needs no permission and works on every phone.
 */
interface CameraCapture {

    /** What the Capture screen should show for the camera. */
    val state: StateFlow<CameraState>

    /**
     * Ask for the camera permission, when [state] is [CameraState.NotYetAsked]. A refusal moves the
     * state to [CameraState.Denied], which offers [openSettings].
     */
    fun ask()

    /**
     * Photograph the board and hand the photo to [onScan]. Does nothing unless [state] is
     * [CameraState.Ready], and calls nothing if no photo could be taken.
     */
    fun capture(onScan: (Scan) -> Unit)

    /** Open this app's page in Android settings, where a refused camera permission can be allowed. */
    fun openSettings()

    /**
     * The live preview, and the camera behind it: it opens the camera while it is on screen and
     * closes it when it goes away.
     */
    @Composable
    fun Preview(modifier: Modifier)
}
