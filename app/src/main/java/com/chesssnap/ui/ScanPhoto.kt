package com.chesssnap.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.chesssnap.R
import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.Scan
import com.chesssnap.scan.Photos
import kotlin.math.roundToInt

/**
 * The Scan's photo with the Board Read drawn over it: the detected board outlined, the 8×8 grid laid
 * on it in the perspective the board was photographed at, and one ghost piece per square the read put
 * a piece on.
 *
 * A ghost is semi-transparent so the photo's own piece stays visible underneath it, which is the whole
 * point of the screen: the owner compares what the app read with what they can see. It is placed from
 * the read's own Outline and Orientation, through the same fitted rectangle the grid and the outline
 * are drawn through, so choosing the other reading renames every ghost's square without leaving it
 * behind. Each square is announced with its name, its piece or emptiness, and whether it is unclear,
 * so a read can be checked without sight.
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
    // One wrapper per decoded photo, so the overlay below is not rebuilt for want of a new instance.
    val image = remember(photo) { photo?.asImageBitmap() }
    val description = stringResource(
        if (image == null) {
            R.string.confirm_photo_unavailable_description
        } else {
            R.string.confirm_photo_description
        },
    )

    Box(
        modifier = modifier.semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (image == null) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                BoardReadPreview(board = board, modifier = Modifier.size(minOf(maxWidth, maxHeight) * 0.9f))
            }
        } else {
            PhotoWithRead(photo = image, board = board, modifier = Modifier.fillMaxSize())
        }
    }
}

/** The decoded photo, its grid and outline, and the read's ghosts, all inside one fitted rectangle. */
@Composable
private fun PhotoWithRead(
    photo: ImageBitmap,
    board: RecognitionResult.BoardRead,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier = modifier) {
        val photoRect = remember(photo, constraints) {
            fittedPhotoRect(
                photoWidth = photo.width.toFloat(),
                photoHeight = photo.height.toFloat(),
                boxWidth = constraints.maxWidth.toFloat(),
                boxHeight = constraints.maxHeight.toFloat(),
            )
        }
        val ghosts = remember(board, photoRect) { ghostSquares(board, photoRect) }

        Canvas(modifier = Modifier.fillMaxSize()) {
            if (photoRect.width <= 0f || photoRect.height <= 0f) return@Canvas

            drawImage(
                image = photo,
                dstOffset = IntOffset(photoRect.left.roundToInt(), photoRect.top.roundToInt()),
                dstSize = IntSize(photoRect.width.roundToInt(), photoRect.height.roundToInt()),
            )

            // Every line is drawn twice — a dark underlay and a light line over it — so the grid stays
            // visible on a pale board and on a dark one.
            for (line in boardGridLines(board.quad)) {
                val from = photoRect.onPhoto(line.from)
                val to = photoRect.onPhoto(line.to)
                drawLine(GridUnderlay, from, to, strokeWidth = 3.dp.toPx())
                drawLine(GridInk, from, to, strokeWidth = 1.5.dp.toPx())
            }

            // The detected quad itself, drawn heavier than the grid: it is the rectangle being trusted.
            val corners = board.quad.corners
            for (index in corners.indices) {
                val from = photoRect.onPhoto(corners[index])
                val to = photoRect.onPhoto(corners[(index + 1) % corners.size])
                drawLine(BoardOutlineUnderlay, from, to, strokeWidth = 5.dp.toPx())
                drawLine(BoardOutlineInk, from, to, strokeWidth = 2.dp.toPx())
            }
        }

        // Nothing to place a ghost on when the photo has no room in the box it was given.
        if (photoRect.width > 0f && photoRect.height > 0f) {
            for (ghost in ghosts) {
                PhotoGhost(ghost = ghost)
            }
        }
    }
}

/**
 * One square of the read over the photo: the piece the app read there, at [GHOST_PIECE_ALPHA] so the
 * photo shows through, and the editor's marker when the read was unsure.
 *
 * The square's words are the node's own content description, so a screen reader hears the square once
 * however many images are drawn on it.
 */
@Composable
private fun PhotoGhost(ghost: GhostSquare) {
    val description = squareDescription(ghost.square, ghost.piece, ghost.unclear)
    val side = with(LocalDensity.current) { ghost.side.toDp() }

    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    x = (ghost.centre.x - ghost.side / 2f).roundToInt(),
                    y = (ghost.centre.y - ghost.side / 2f).roundToInt(),
                )
            }
            .size(side)
            .semantics { contentDescription = description }
            // The ghost image is decoration; this tag is how a screen test sees that the read was
            // drawn over the photo rather than only described.
            .then(if (ghost.piece == null) Modifier else Modifier.testTag(ghostPieceTag(ghost.square))),
        contentAlignment = Alignment.Center,
    ) {
        ghost.piece?.let { piece ->
            PieceImage(
                piece = piece,
                modifier = Modifier
                    .matchParentSize()
                    .alpha(GHOST_PIECE_ALPHA),
            )
        }

        if (ghost.unclear) {
            UnclearSquareMarker(Modifier.align(Alignment.TopEnd).padding(1.dp))
        }
    }
}

/**
 * How solid a ghost piece is drawn: the photo's own piece has to stay readable underneath it, because
 * comparing the two is what the screen is for.
 */
private const val GHOST_PIECE_ALPHA = 0.5f

/**
 * The largest side a photo is decoded at for the overlay: it is drawn to a phone's screen, so there is
 * no reason to hold it at the resolution the Recogniser will use.
 */
internal const val MAX_PHOTO_SIDE = 1024

// The grid and quad need colours of their own: they sit on a photograph, not on the app's theme.
private val GridUnderlay = Color(0xCC000000)
private val GridInk = Color(0xFFF5F5F5)
