package com.chesssnap.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.chesssnap.R
import com.chesssnap.recognition.PhotoPoint
import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.Scan
import com.chesssnap.scan.Photos
import kotlin.math.roundToInt

/**
 * The Scan's photo with the Board Read drawn over it: the detected board outlined, and the 8×8 grid
 * laid on it, in the perspective the board was photographed at.
 *
 * The photo is decoded into memory from the Scan's own bytes and never leaves it (ADR-0003); a Scan's
 * photo is already upright, so the quad's fractions of the photo land where the Recogniser meant them.
 * A photo no decoder can read — a broken Scan — falls back to the board that was read, so the owner
 * can still check it rather than face a blank screen.
 */
@Composable
internal fun ScanBoardPhoto(
    scan: Scan,
    board: RecognitionResult.BoardRead,
    modifier: Modifier = Modifier,
) {
    val photo = remember(scan) { Photos.decode(scan.image, maxSide = MAX_PHOTO_SIDE) }
    val description = stringResource(
        if (photo == null) {
            R.string.confirm_photo_unavailable_description
        } else {
            R.string.confirm_photo_description
        },
    )

    Box(
        modifier = modifier.semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (photo == null) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                BoardReadPreview(board = board, modifier = Modifier.size(minOf(maxWidth, maxHeight) * 0.9f))
            }
        } else {
            PhotoOverlay(photo = photo.asImageBitmap(), board = board, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun PhotoOverlay(
    photo: ImageBitmap,
    board: RecognitionResult.BoardRead,
    modifier: Modifier,
) {
    Canvas(modifier) {
        val rect = fittedPhotoRect(photo.width.toFloat(), photo.height.toFloat(), size.width, size.height)
        if (rect.width <= 0f || rect.height <= 0f) return@Canvas

        drawImage(
            image = photo,
            dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
            dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
        )

        // The Board Read's corners are fractions of the photo, so they land on the photo as drawn.
        fun onPhoto(point: PhotoPoint): Offset = Offset(
            x = rect.left + point.x * rect.width,
            y = rect.top + point.y * rect.height,
        )

        // Every line is drawn twice — a dark underlay and a light line over it — so the grid stays
        // visible on a pale board and on a dark one.
        for (line in boardGridLines(board.quad)) {
            val from = onPhoto(line.from)
            val to = onPhoto(line.to)
            drawLine(GridUnderlay, from, to, strokeWidth = 3.dp.toPx())
            drawLine(GridInk, from, to, strokeWidth = 1.5.dp.toPx())
        }

        // The detected quad itself, drawn heavier than the grid: it is the rectangle being trusted.
        val corners = listOf(board.quad.topLeft, board.quad.topRight, board.quad.bottomRight, board.quad.bottomLeft)
        for (index in corners.indices) {
            val from = onPhoto(corners[index])
            val to = onPhoto(corners[(index + 1) % corners.size])
            drawLine(QuadUnderlay, from, to, strokeWidth = 5.dp.toPx())
            drawLine(QuadInk, from, to, strokeWidth = 2.dp.toPx())
        }
    }
}

/**
 * The largest side a photo is decoded at for the overlay: it is drawn to a phone's screen, so there is
 * no reason to hold it at the resolution the Recogniser will use.
 */
internal const val MAX_PHOTO_SIDE = 1024

// The grid and quad need colours of their own: they sit on a photograph, not on the app's theme.
private val GridUnderlay = Color(0xCC000000)
private val GridInk = Color(0xFFF5F5F5)
private val QuadUnderlay = Color(0xCC000000)
private val QuadInk = Color(0xFFFFC107)
