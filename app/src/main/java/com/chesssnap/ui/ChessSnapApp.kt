package com.chesssnap.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.chesssnap.camera.CameraCapture
import com.chesssnap.recognition.BoardRecogniser
import com.chesssnap.recognition.Scan
import com.chesssnap.scan.ScanFlow
import com.chesssnap.scan.ScanState
import kotlinx.coroutines.launch

/**
 * The screens, wired to the one seam: Capture asks for a photo — with the shutter or from the
 * gallery — [BoardRecogniser] reads the Scan, and Confirm shows what was read (ADR-0005).
 *
 * The recogniser, the camera and the gallery are parameters so that a screen test drives the whole
 * path through fakes, rather than stubbing CameraX, a permission dialog or a photo picker. The app
 * itself runs on [com.chesssnap.recognition.FakeBoardRecogniser] until the real recogniser lands
 * (#7) and on CameraX for the camera, which is what makes both routes work today.
 */
@Composable
fun ChessSnapApp(
    recogniser: BoardRecogniser,
    cameraCapture: CameraCapture,
    modifier: Modifier = Modifier,
    galleryPicker: GalleryPicker = rememberGalleryPicker(),
) {
    val flow = remember(recogniser) { ScanFlow(recogniser) }
    val scope = rememberCoroutineScope()
    // The Scan→Confirm state lives in composition: turning the phone starts again at Capture. Holding
    // it beyond composition means keeping the photo in a ViewModel, which no issue has claimed yet.
    val state by flow.state.collectAsState()
    val cameraState by cameraCapture.state.collectAsState()

    // A photo from the shutter and a photo from the gallery take the same path from here.
    val readScan: (Scan) -> Unit = { scan -> scope.launch { flow.onScan(scan) } }

    when (val current = state) {
        ScanState.Choosing -> CaptureScreen(
            cameraState = cameraState,
            preview = { previewModifier -> cameraCapture.Preview(previewModifier) },
            onShutter = { cameraCapture.capture(readScan) },
            onTurnOnCamera = cameraCapture::ask,
            onOpenSettings = cameraCapture::openSettings,
            onChoosePhoto = { galleryPicker.pick(readScan) },
            modifier = modifier,
        )

        is ScanState.Reading -> ReadingScreen(modifier = modifier)

        is ScanState.Read -> ConfirmScreen(
            scan = current.scan,
            result = current.result,
            // TODO(#8): open the board editor with the board that was confirmed.
            onUseBoard = {},
            onRetake = flow::startAgain,
            onChooseAnother = { galleryPicker.pick(readScan) },
            modifier = modifier,
        )
    }
}
