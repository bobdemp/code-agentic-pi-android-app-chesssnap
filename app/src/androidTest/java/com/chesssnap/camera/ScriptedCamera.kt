package com.chesssnap.camera

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.chesssnap.recognition.Scan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * A camera with its state scripted and one photo to hand over, so a screen test drives every camera
 * state and the shutter without camera hardware or a permission dialog.
 */
class ScriptedCamera(
    initial: CameraState = CameraState.NotYetAsked,
    private val photo: Scan? = null,
) : CameraCapture {

    private val current = MutableStateFlow(initial)
    override val state: StateFlow<CameraState> = current

    /** How many times the owner was asked to turn the camera on. */
    var asks = 0
        private set

    /** How many times the owner asked to open Android's settings from Capture. */
    var settingsOpened = 0
        private set

    override fun ask() {
        asks++
    }

    override fun capture(onScan: (Scan) -> Unit) {
        photo?.let(onScan)
    }

    override fun openSettings() {
        settingsOpened++
    }

    @Composable
    override fun Preview(modifier: Modifier) {
        // There is no camera here; the screen only needs the space the preview would fill.
        Box(modifier)
    }
}
