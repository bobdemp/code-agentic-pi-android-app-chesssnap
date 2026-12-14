package com.chesssnap.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.chesssnap.camera.CameraCapture
import com.chesssnap.editor.BoardEditorState
import com.chesssnap.export.ExportActions
import com.chesssnap.licence.LicenceNotice
import com.chesssnap.recognition.BoardRecogniser
import com.chesssnap.recognition.Scan
import com.chesssnap.scan.ScanFlow
import com.chesssnap.scan.ScanState
import kotlinx.coroutines.launch

/**
 * The screens, wired to the one seam: Capture asks for a photo — with the shutter or from the
 * gallery — [BoardRecogniser] reads the Scan, Confirm shows what was read (ADR-0005), and Use board
 * hands it to the editor, which corrects the one Position everything downstream exports (ADR-0011).
 * Adjust board opens over Confirm on any read (ADR-0013): the owner moves the board's outline and the
 * same Scan is read again inside it, which is the way back from a board the Recogniser misplaced.
 * From the editor, Position details declares what a photograph cannot show and Export writes the same
 * Position as FEN and PGN (ADR-0012); both come back to the board they were opened from.
 *
 * Licence notices opens over whichever screen the owner is on and comes back to it, so the Scan in
 * progress is not lost by looking at what the app ships — Capture and Export both lead there.
 *
 * The recogniser, the camera and the gallery are parameters so that a screen test drives the whole
 * path through fakes, rather than stubbing CameraX, a permission dialog or a photo picker. The app
 * itself runs on the recogniser [com.chesssnap.recognition.boardRecogniser] picks — the real one when
 * the build carries its weights, the fake otherwise — and on CameraX for the camera, which is what
 * makes both routes work. [exportActions] is the matching boundary for Export: the clipboard and the
 * share sheet exactly as the app hands them to the operating system, so a device smoke test can
 * assert both payloads without a chooser on screen.
 */
@Composable
fun ChessSnapApp(
    recogniser: BoardRecogniser,
    cameraCapture: CameraCapture,
    modifier: Modifier = Modifier,
    galleryPicker: GalleryPicker = rememberGalleryPicker(),
    // Null rather than a default that reads the asset: the notice is parsed when the owner opens it,
    // not on the app's launch path. A screen test passes the notice it wants to see.
    licenceNotice: LicenceNotice? = null,
    exportActions: ExportActions = rememberExportActions(),
) {
    val flow = remember(recogniser) { ScanFlow(recogniser) }
    val scope = rememberCoroutineScope()
    // The Scan→Confirm state lives in composition: turning the phone starts again at Capture. Holding
    // it beyond composition means keeping the photo in a ViewModel, which no issue has claimed yet.
    val state by flow.state.collectAsState()
    val cameraState by cameraCapture.state.collectAsState()
    var showingLicenceNotice by remember { mutableStateOf(false) }
    // The editor's state lives beside the Scan→Confirm state, for the same reason: no issue has claimed
    // a ViewModel yet, so turning the phone starts the whole path again at Capture.
    var editing by remember { mutableStateOf<BoardEditorState?>(null) }
    // Position details and Export are opened over the editor and return to it: the board — and the
    // Position every Correction made — is still there when the owner comes back.
    var showingPositionDetails by remember { mutableStateOf(false) }
    var showingExport by remember { mutableStateOf(false) }
    // The outline the owner is adjusting over the Scan it belongs to (ADR-0013). Like the rest of the
    // Scan path it lives in composition: turning the phone starts again at Capture.
    var adjustingOutline by remember { mutableStateOf<OutlineAdjustment?>(null) }

    // A photo from the shutter and a photo from the gallery take the same path from here.
    val readScan: (Scan) -> Unit = { scan -> scope.launch { flow.onScan(scan) } }

    if (showingLicenceNotice) {
        LicenceNoticeScreen(
            notice = licenceNotice ?: rememberLicenceNotice(),
            onBack = { showingLicenceNotice = false },
            modifier = modifier,
        )
        return
    }

    // Correcting the board takes the whole screen: it is the Position the owner is about to export.
    val editor = editing
    if (editor != null) {
        if (showingExport) {
            ExportScreen(
                position = editor.position,
                onBack = { showingExport = false },
                onShowLicenceNotice = { showingLicenceNotice = true },
                modifier = modifier,
                actions = exportActions,
            )
            return
        }

        if (showingPositionDetails) {
            PositionDetailsScreen(
                position = editor.position,
                onPositionChange = { position -> editing = editing?.copy(position = position) },
                onDone = { showingPositionDetails = false },
                modifier = modifier,
            )
            return
        }

        BoardEditorScreen(
            state = editor,
            onStateChange = { editing = it },
            onBack = { editing = null },
            onShowPositionDetails = { showingPositionDetails = true },
            onShowExport = { showingExport = true },
            modifier = modifier,
        )
        return
    }

    when (val current = state) {
        ScanState.Choosing -> CaptureScreen(
            cameraState = cameraState,
            preview = { previewModifier -> cameraCapture.Preview(previewModifier) },
            onShutter = { cameraCapture.capture(readScan) },
            onTurnOnCamera = cameraCapture::ask,
            onOpenSettings = cameraCapture::openSettings,
            onChoosePhoto = { galleryPicker.pick(readScan) },
            onShowLicenceNotice = { showingLicenceNotice = true },
            modifier = modifier,
        )

        is ScanState.Reading -> ReadingScreen(modifier = modifier)

        is ScanState.Read -> {
            // The adjustment belongs to this Scan and no other. It is cleared when the read it started
            // finishes, so the result that read produced is what Confirm shows — even when that result
            // is a singleton failure with no identity of its own.
            val adjustment = adjustingOutline?.takeIf { it.scan === current.scan }
            if (adjustment == null) {
                ConfirmScreen(
                    scan = current.scan,
                    result = current.result,
                    onUseBoard = { board ->
                        editing = BoardEditorState.of(board)
                        showingPositionDetails = false
                        showingExport = false
                    },
                    onRetake = flow::startAgain,
                    onChooseAnother = { galleryPicker.pick(readScan) },
                    onAdjust = { outline ->
                        adjustingOutline = OutlineAdjustment(current.scan, outline)
                    },
                    modifier = modifier,
                )
            } else {
                AdjustOutlineScreen(
                    scan = adjustment.scan,
                    outline = adjustment.outline,
                    onRead = { outline ->
                        scope.launch {
                            flow.onScan(adjustment.scan, outline)
                            // The read is on screen in place of the one being adjusted: the adjustment
                            // is spent. Clearing after it (rather than before) keeps Confirm from
                            // flashing the old read while the new one runs.
                            adjustingOutline = null
                        }
                    },
                    onCancel = { adjustingOutline = null },
                    modifier = modifier,
                )
            }
        }
    }
}
