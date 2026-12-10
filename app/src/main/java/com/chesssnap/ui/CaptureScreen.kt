package com.chesssnap.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chesssnap.R
import com.chesssnap.camera.CameraState

/**
 * The Capture screen (wireframe 1 in `app/docs/design/screens.md`).
 *
 * It is the application's launch screen: title, the camera preview with a board guide frame, the
 * guidance line, and the shutter and gallery affordances. The state of the camera comes from
 * [com.chesssnap.camera.CameraCapture]; a camera that is refused, missing or not yet turned on is
 * explained here, and the gallery affordance stays on screen in every one of those states, so a
 * phone whose camera cannot be used can still read a board.
 *
 * The composer is handed the state, the preview slot and the actions rather than the camera itself,
 * so a screen test drives each state and each control without camera hardware or a permission
 * dialog.
 *
 * The Licence notices affordance lives here because Capture is the screen every route passes
 * through; Export carries its own "Licence notices" row (wireframe 5 in `app/docs/design/screens.md`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureScreen(
    cameraState: CameraState,
    preview: @Composable (Modifier) -> Unit,
    onShutter: () -> Unit,
    onTurnOnCamera: () -> Unit,
    onOpenSettings: () -> Unit,
    onChoosePhoto: () -> Unit,
    onShowLicenceNotice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shutterDescription = stringResource(R.string.capture_shutter_description)
    val licenceDescription = stringResource(R.string.licence_notice_action_description)
    val galleryDescription = stringResource(R.string.capture_gallery_description)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    TextButton(
                        onClick = onShowLicenceNotice,
                        modifier = Modifier.semantics { contentDescription = licenceDescription },
                    ) {
                        Text(stringResource(R.string.licence_notice_action_label))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CameraPreviewArea(
                cameraState = cameraState,
                preview = preview,
                onTurnOnCamera = onTurnOnCamera,
                onOpenSettings = onOpenSettings,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )

            Spacer(Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.capture_guidance),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(24.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onShutter,
                    // The camera can only photograph the board while its preview is running.
                    enabled = cameraState == CameraState.Ready,
                    modifier = Modifier.semantics(mergeDescendants = true) {
                        contentDescription = shutterDescription
                    },
                ) {
                    ShutterGlyph()
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.capture_shutter_label))
                }

                OutlinedButton(
                    onClick = onChoosePhoto,
                    modifier = Modifier.semantics(mergeDescendants = true) {
                        contentDescription = galleryDescription
                    },
                ) {
                    GalleryGlyph()
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.capture_gallery_label))
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * The preview area: the live camera with the board guide frame, or the plain answer to why there is
 * no camera to show. The preview is composed in every state, because it is what opens the camera
 * while Capture is on screen; an explanation is drawn opaquely over it when there is no camera to see.
 */
@Composable
private fun CameraPreviewArea(
    cameraState: CameraState,
    preview: @Composable (Modifier) -> Unit,
    onTurnOnCamera: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    val description = stringResource(
        when (cameraState) {
            CameraState.Ready -> R.string.capture_preview_ready_description
            CameraState.Working -> R.string.capture_preview_working_description
            CameraState.NotYetAsked -> R.string.capture_preview_not_asked_description
            CameraState.Denied -> R.string.capture_preview_denied_description
            CameraState.Unavailable -> R.string.capture_preview_unavailable_description
        },
    )

    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline), shape = shape)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        preview(Modifier.fillMaxSize())

        when (cameraState) {
            CameraState.Ready, CameraState.Working -> BoardGuideFrame()

            CameraState.NotYetAsked -> CameraExplanation(
                message = R.string.capture_camera_not_asked_message,
                action = {
                    DescribedAction(
                        label = R.string.capture_turn_on_camera_label,
                        description = R.string.capture_turn_on_camera_description,
                        onClick = onTurnOnCamera,
                    )
                },
            )

            CameraState.Denied -> CameraExplanation(
                message = R.string.capture_camera_denied_message,
                action = {
                    DescribedAction(
                        label = R.string.capture_open_settings_label,
                        description = R.string.capture_open_settings_description,
                        onClick = onOpenSettings,
                    )
                },
            )

            CameraState.Unavailable -> CameraExplanation(
                message = R.string.capture_camera_unavailable_message,
            )
        }

        if (cameraState == CameraState.Working) {
            // The last frame stays visible under a scrim and a spinner: the photo is being taken.
            Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.4f)))
            CircularProgressIndicator()
        }
    }
}

/** Why the camera is not showing its preview, and the one thing the owner can do about it. */
@Composable
private fun CameraExplanation(
    @StringRes message: Int,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(message),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )

        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}

@Composable
private fun BoardGuideFrame() {
    // The board guide frame: the square the owner has to fill with the board.
    Box(
        modifier = Modifier
            .fillMaxWidth(0.7f)
            .aspectRatio(1f)
            .border(
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(8.dp),
            ),
    )
}

/** The shutter affordance: a ring around a filled dot, drawn so the shell needs no icon library. */
@Composable
private fun ShutterGlyph() {
    val color = LocalContentColor.current
    Canvas(modifier = Modifier.size(20.dp)) {
        val strokeWidth = 2.dp.toPx()
        drawCircle(
            color = color,
            radius = size.minDimension / 2 - strokeWidth / 2,
            style = Stroke(width = strokeWidth),
        )
        drawCircle(color = color, radius = size.minDimension / 4)
    }
}

/** The gallery affordance: a framed picture, drawn so the shell needs no icon library. */
@Composable
private fun GalleryGlyph() {
    val color = LocalContentColor.current
    Canvas(modifier = Modifier.size(20.dp)) {
        val strokeWidth = 2.dp.toPx()
        drawRoundRect(
            color = color,
            cornerRadius = CornerRadius(3.dp.toPx()),
            style = Stroke(width = strokeWidth),
        )
        drawCircle(
            color = color,
            radius = 2.dp.toPx(),
            center = Offset(size.width * 0.32f, size.height * 0.32f),
        )
        val landscape = Path().apply {
            moveTo(size.width * 0.16f, size.height * 0.80f)
            lineTo(size.width * 0.44f, size.height * 0.48f)
            lineTo(size.width * 0.68f, size.height * 0.80f)
            close()
        }
        drawPath(landscape, color = color)
    }
}
