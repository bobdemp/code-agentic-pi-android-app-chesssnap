package com.chesssnap.ui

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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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

/**
 * The Capture screen shell (wireframe 1 in `app/docs/design/screens.md`).
 *
 * It is the application's launch screen: title, an empty preview area with a board guide frame,
 * the guidance line, and the shutter and gallery affordances. Neither affordance does anything
 * yet — camera capture and the gallery picker arrive with issue #4 — but both stay real,
 * screen-reader-usable buttons so the shell is testable on a virtualised phone as it stands.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaptureScreen(modifier: Modifier = Modifier) {
    val shutterDescription = stringResource(R.string.capture_shutter_description)
    val galleryDescription = stringResource(R.string.capture_gallery_description)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.app_name)) })
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BoardPreview(modifier = Modifier.fillMaxWidth().weight(1f))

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
                    // TODO(#4): open the camera and scan the framed board.
                    onClick = {},
                    modifier = Modifier.semantics(mergeDescendants = true) {
                        contentDescription = shutterDescription
                    },
                ) {
                    ShutterGlyph()
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.capture_shutter_label))
                }

                OutlinedButton(
                    // TODO(#4): open the system photo picker and scan the chosen image.
                    onClick = {},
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

@Composable
private fun BoardPreview(modifier: Modifier = Modifier) {
    val previewDescription = stringResource(R.string.capture_preview_description)
    val previewShape = RoundedCornerShape(16.dp)

    Box(
        modifier = modifier
            .clip(previewShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(border = BorderStroke(2.dp, MaterialTheme.colorScheme.outline), shape = previewShape)
            .semantics { contentDescription = previewDescription },
        contentAlignment = Alignment.Center,
    ) {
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
