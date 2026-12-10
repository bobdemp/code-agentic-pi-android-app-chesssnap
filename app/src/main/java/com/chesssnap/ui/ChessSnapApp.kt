package com.chesssnap.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import com.chesssnap.recognition.BoardRecogniser
import com.chesssnap.scan.ScanFlow
import com.chesssnap.scan.ScanState
import kotlinx.coroutines.launch

/**
 * The screens, wired to the one seam: Capture asks for a photo, [BoardRecogniser] reads the Scan, and
 * Confirm shows what was read (ADR-0005).
 *
 * Both dependencies are parameters so that a screen test drives the whole path through a fake
 * recogniser and a gallery that hands over a photo, rather than stubbing a platform API. The app
 * itself runs on [com.chesssnap.recognition.FakeBoardRecogniser] until the real recogniser lands
 * (#7), which is what makes the gallery route work end to end today.
 */
@Composable
fun ChessSnapApp(
    recogniser: BoardRecogniser,
    modifier: Modifier = Modifier,
    galleryPicker: GalleryPicker = rememberGalleryPicker(),
) {
    val flow = remember(recogniser) { ScanFlow(recogniser) }
    val scope = rememberCoroutineScope()
    // TODO(#5): hold the flow beyond composition, so rotating the phone keeps the chosen photo.
    val state by flow.state.collectAsState()

    val choosePhoto: () -> Unit = {
        galleryPicker.pick { scan -> scope.launch { flow.onScan(scan) } }
    }

    when (val current = state) {
        ScanState.Choosing -> CaptureScreen(onChoosePhoto = choosePhoto, modifier = modifier)

        is ScanState.Reading -> ReadingScreen(modifier = modifier)

        is ScanState.Read -> ConfirmScreen(
            result = current.result,
            // TODO(#8): open the board editor with the board that was read.
            onUseBoard = {},
            onRetake = flow::startAgain,
            onChooseAnother = choosePhoto,
            modifier = modifier,
        )
    }
}
