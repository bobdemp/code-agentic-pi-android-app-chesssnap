package com.chesssnap.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.chesssnap.R
import com.chesssnap.recognition.BoardCorner
import com.chesssnap.recognition.BoardQuad
import com.chesssnap.recognition.PhotoPoint
import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.Scan
import com.chesssnap.scan.Photos
import kotlin.math.roundToInt

/** The Scan whose outline is being adjusted, the read it belongs to, and the outline it starts from. */
internal data class OutlineAdjustment(
    val scan: Scan,
    val outline: BoardQuad,
    /** The read that proposed the outline: an adjustment belongs to that read and no other. */
    val read: RecognitionResult,
)

/**
 * The outline the Recogniser found (or the one Adjust starts from when it found none) over the Scan's
 * photo, with a corner the owner can drag (ADR-0013).
 *
 * The owner moves the four corners onto the board and presses Read board: the Scan is read again
 * inside exactly this outline, so a photo whose board the Recogniser placed wrongly — or could not
 * find at all — does not have to be retaken. The photo is decoded in memory and never leaves it
 * (ADR-0003). A photo no decoder can read has no outline to drag, so the screen says so and offers
 * only Cancel.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdjustOutlineScreen(
    scan: Scan,
    outline: BoardQuad,
    onRead: (BoardQuad) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The starting outline comes from the read, so it is remembered against both: a new Scan or a new
    // proposal starts the adjustment again rather than keeping corners from another board.
    var adjusted by remember(scan, outline) { mutableStateOf(outline) }
    val photo = remember(scan) { Photos.decode(scan.image, maxSide = MAX_PHOTO_SIDE) }

    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.adjust_title)) }) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (photo == null) {
                Text(
                    text = stringResource(R.string.adjust_photo_unavailable_message),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(24.dp))
                DescribedAction(
                    label = R.string.adjust_cancel_label,
                    description = R.string.adjust_cancel_description,
                    onClick = onCancel,
                    outlined = true,
                )
            } else {
                Text(
                    text = stringResource(R.string.adjust_guidance),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(12.dp))

                OutlineOverlay(
                    photo = photo.asImageBitmap(),
                    outline = adjusted,
                    onCornerMoved = { corner, point -> adjusted = adjusted.movedTo(corner, point) },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )

                if (!adjusted.isUsableOutline) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.adjust_crossed_message),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                }

                Spacer(Modifier.height(16.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    DescribedAction(
                        label = R.string.adjust_cancel_label,
                        description = R.string.adjust_cancel_description,
                        onClick = onCancel,
                        outlined = true,
                    )
                    DescribedAction(
                        label = R.string.adjust_read_label,
                        description = R.string.adjust_read_description,
                        onClick = { onRead(adjusted) },
                        enabled = adjusted.isUsableOutline,
                    )
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/**
 * The photo with the outline drawn over it and a handle on each corner.
 *
 * The photo and the outline share one fitted rectangle, as on Confirm, so a corner's fraction of the
 * photo is the point the handle sits on and the point the Recogniser will warp to.
 */
@Composable
private fun OutlineOverlay(
    photo: ImageBitmap,
    outline: BoardQuad,
    onCornerMoved: (BoardCorner, PhotoPoint) -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.adjust_photo_description)
    val handlePx = with(LocalDensity.current) { HANDLE_TOUCH_SIZE.toPx() }

    BoxWithConstraints(modifier = modifier.semantics { contentDescription = description }) {
        val boxWidth = constraints.maxWidth.toFloat()
        val boxHeight = constraints.maxHeight.toFloat()
        val rect = fittedPhotoRect(photo.width.toFloat(), photo.height.toFloat(), boxWidth, boxHeight)

        Canvas(Modifier.matchParentSize()) {
            if (rect.width <= 0f || rect.height <= 0f) return@Canvas

            drawImage(
                image = photo,
                dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
                dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
            )

            val points = outline.corners.map { point ->
                Offset(rect.left + point.x * rect.width, rect.top + point.y * rect.height)
            }
            for (index in points.indices) {
                val from = points[index]
                val to = points[(index + 1) % points.size]
                drawLine(BoardOutlineUnderlay, from, to, strokeWidth = 5.dp.toPx())
                drawLine(BoardOutlineInk, from, to, strokeWidth = 2.dp.toPx())
            }
        }

        if (rect.width <= 0f || rect.height <= 0f) return@BoxWithConstraints

        for (corner in BoardCorner.entries) {
            val point = outline.corner(corner)
            // The handle's centre is the corner, and the handle itself is held inside the overlay so
            // every corner stays reachable by touch even when the board sits at the photo's edge.
            val left = rect.left + point.x * rect.width - handlePx / 2f
            val top = rect.top + point.y * rect.height - handlePx / 2f
            CornerHandle(
                corner = corner,
                point = point,
                rect = rect,
                onCornerMoved = onCornerMoved,
                modifier = Modifier.offset {
                    IntOffset(
                        x = left.roundToInt().coerceIn(0, (boxWidth - handlePx).roundToInt().coerceAtLeast(0)),
                        y = top.roundToInt().coerceIn(0, (boxHeight - handlePx).roundToInt().coerceAtLeast(0)),
                    )
                },
            )
        }
    }
}

/**
 * One draggable corner: a dot on the outline, a target big enough for a thumb, and four accessibility
 * actions so a screen-reader user can move it without a drag.
 */
@Composable
private fun CornerHandle(
    corner: BoardCorner,
    point: PhotoPoint,
    rect: PhotoRect,
    onCornerMoved: (BoardCorner, PhotoPoint) -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(
        R.string.adjust_corner_description,
        stringResource(cornerName(corner)),
    )
    val left = stringResource(R.string.adjust_corner_left_description)
    val right = stringResource(R.string.adjust_corner_right_description)
    val up = stringResource(R.string.adjust_corner_up_description)
    val down = stringResource(R.string.adjust_corner_down_description)

    // The handle under the finger is rebuilt as the outline moves, so a drag reads the corner as it
    // stands now rather than the one the gesture started on.
    val latestPoint by rememberUpdatedState(point)
    fun moved(from: PhotoPoint, dx: Float, dy: Float): PhotoPoint =
        PhotoPoint(x = from.x + dx, y = from.y + dy)

    Box(
        modifier = modifier
            .size(HANDLE_TOUCH_SIZE)
            .semantics {
                contentDescription = description
                customActions = listOf(
                    CustomAccessibilityAction(left) {
                        onCornerMoved(corner, moved(latestPoint, -NUDGE_STEP, 0f).clampedToPhoto())
                        true
                    },
                    CustomAccessibilityAction(right) {
                        onCornerMoved(corner, moved(latestPoint, NUDGE_STEP, 0f).clampedToPhoto())
                        true
                    },
                    CustomAccessibilityAction(up) {
                        onCornerMoved(corner, moved(latestPoint, 0f, -NUDGE_STEP).clampedToPhoto())
                        true
                    },
                    CustomAccessibilityAction(down) {
                        onCornerMoved(corner, moved(latestPoint, 0f, NUDGE_STEP).clampedToPhoto())
                        true
                    },
                )
            }
            .pointerInput(corner, rect) {
                var current = latestPoint
                detectDragGestures(
                    // A drag starts from where the corner stands now, which may be where a screen
                    // reader's nudge left it since the last gesture.
                    onDragStart = { current = latestPoint },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        current = PhotoPoint(
                            x = current.x + dragAmount.x / rect.width,
                            y = current.y + dragAmount.y / rect.height,
                        ).clampedToPhoto()
                        onCornerMoved(corner, current)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(HANDLE_DOT_SIZE)
                .clip(CircleShape)
                .background(BoardOutlineInk)
                .border(2.dp, Color.White, CircleShape),
        )
    }
}

/** The corner a handle is on, named for a screen reader. */
private fun cornerName(corner: BoardCorner): Int = when (corner) {
    BoardCorner.TOP_LEFT -> R.string.adjust_corner_top_left
    BoardCorner.TOP_RIGHT -> R.string.adjust_corner_top_right
    BoardCorner.BOTTOM_RIGHT -> R.string.adjust_corner_bottom_right
    BoardCorner.BOTTOM_LEFT -> R.string.adjust_corner_bottom_left
}

/** A thumb-sized target: big enough to grab without covering the corner it marks. */
private val HANDLE_TOUCH_SIZE = 48.dp

/** The dot drawn on the corner itself. */
private val HANDLE_DOT_SIZE = 20.dp

/** How far one accessibility nudge moves a corner: a hundredth of the photo. */
private const val NUDGE_STEP = 0.01f
