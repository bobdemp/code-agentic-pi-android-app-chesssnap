package com.chesssnap.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.chesssnap.R
import com.chesssnap.core.Color as PieceColor
import com.chesssnap.core.Piece
import com.chesssnap.core.PieceType
import com.chesssnap.core.Square
import com.chesssnap.editor.BoardEditorState
import com.chesssnap.editor.Brush
import com.chesssnap.recognition.Orientation
import kotlin.math.roundToInt

/**
 * Correct the board (wireframe 3 in `app/docs/design/screens.md`): the board the read produced, laid
 * out with its coordinates, and every Correction within one tap.
 *
 * The screen is stateless: it shows the [BoardEditorState] it is given and hands back the state every
 * Correction makes, so the Position the owner edits here is the one Confirm handed on and the one
 * Position details and Export will read (ADR-0011). Tap a square then a palette piece to place it, or
 * choose the piece first and tap every square it goes on — the brush is sticky. A long press, and the
 * empty brush, clear one square without disturbing the rest. A drag moves a piece to another square,
 * and a drag off the board deletes it. Rotate and Flip turn the board with its Position. Initial
 * position and Clear board reset the placement without touching the declared fields.
 *
 * **Every gesture has a non-gesture equivalent**, because a screen reader cannot drag or long-press.
 * Placing a piece is the palette brush and a tap; moving one is the same brush on the destination
 * followed by the empty brush on the source; deleting one is the empty brush and a tap, which is what a
 * long press and a drag off the board do too. Every square is announced with its name and its occupant,
 * every palette entry is announced with the piece it places, and Next unclear moves the owner through
 * exactly the squares the read was unsure about.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardEditorScreen(
    state: BoardEditorState,
    onStateChange: (BoardEditorState) -> Unit,
    onBack: () -> Unit,
    onShowPositionDetails: () -> Unit,
    onShowExport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val backDescription = stringResource(R.string.editor_back_description)
    val rotateDescription = stringResource(R.string.board_rotate_description)
    val flipDescription = stringResource(R.string.board_flip_description)
    // Orientation has two values, and a board seen from the other side is the same board half a turn
    // round: Rotate and Flip are one Correction under the two words owners reach for (ADR-0009).
    val turnTheBoard: () -> Unit = { onStateChange(state.turn()) }

    // System back leaves the editor for Confirm, the same as the Back button does.
    BackHandler { onBack() }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.editor_title)) },
                navigationIcon = {
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.semantics { contentDescription = backDescription },
                    ) {
                        Text(stringResource(R.string.editor_back_label))
                    }
                },
                actions = {
                    TextButton(
                        onClick = turnTheBoard,
                        modifier = Modifier.semantics { contentDescription = rotateDescription },
                    ) {
                        Text(stringResource(R.string.board_rotate_label))
                    }
                    TextButton(
                        onClick = turnTheBoard,
                        modifier = Modifier.semantics { contentDescription = flipDescription },
                    ) {
                        Text(stringResource(R.string.board_flip_label))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BoardWithCoordinates(
                state = state,
                onStateChange = onStateChange,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))

            UnclearLine(state = state, onStateChange = onStateChange)

            Spacer(Modifier.height(8.dp))

            PiecePalette(state = state, onStateChange = onStateChange)

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            ) {
                DescribedAction(
                    label = R.string.editor_initial_position_label,
                    description = R.string.editor_initial_position_description,
                    onClick = { onStateChange(state.restoreInitialPosition()) },
                    outlined = true,
                )
                DescribedAction(
                    label = R.string.editor_clear_board_label,
                    description = R.string.editor_clear_board_description,
                    onClick = { onStateChange(state.clearBoard()) },
                    outlined = true,
                )
            }

            Spacer(Modifier.height(8.dp))

            // The two ways on from the board: declare what a photograph could not show, and leave with
            // the Position in the notation another tool can open.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            ) {
                DescribedAction(
                    label = R.string.editor_position_details_label,
                    description = R.string.editor_position_details_description,
                    onClick = onShowPositionDetails,
                    outlined = true,
                )
                DescribedAction(
                    label = R.string.editor_export_label,
                    description = R.string.editor_export_description,
                    onClick = onShowExport,
                )
            }
        }
    }
}

/** The board with its coordinates: files along the top and bottom, ranks down both sides. */
@Composable
private fun BoardWithCoordinates(
    state: BoardEditorState,
    onStateChange: (BoardEditorState) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth - CoordinateSize * 2, maxHeight - CoordinateSize * 2)
            .coerceAtLeast(0.dp)

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            FileCoordinates(state.orientation, side)
            Row {
                RankCoordinates(state.orientation, side)
                BoardGrid(state = state, onStateChange = onStateChange, side = side)
                RankCoordinates(state.orientation, side)
            }
            FileCoordinates(state.orientation, side)
        }
    }
}

@Composable
private fun FileCoordinates(orientation: Orientation, side: Dp) {
    Row(modifier = Modifier.width(side).height(CoordinateSize)) {
        for (file in fileLabels(orientation)) {
            CoordinateLabel(file, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun RankCoordinates(orientation: Orientation, side: Dp) {
    Column(modifier = Modifier.width(CoordinateSize).height(side)) {
        for (rank in rankLabels(orientation)) {
            CoordinateLabel(rank, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun CoordinateLabel(text: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
        Text(text = text, style = MaterialTheme.typography.labelSmall)
    }
}

/** The 8×8 squares, laid out the way round the board is being shown, each one watchable and editable. */
@Composable
private fun BoardGrid(
    state: BoardEditorState,
    onStateChange: (BoardEditorState) -> Unit,
    side: Dp,
) {
    val unclear = remember(state.confidence) { state.unclearSquares.toSet() }
    val shape = RoundedCornerShape(2.dp)

    Column(
        modifier = Modifier
            .size(side)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape),
    ) {
        for (row in 0..7) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                for (column in 0..7) {
                    val square = squareAt(row = row, column = column, orientation = state.orientation)
                    SquareCell(
                        square = square,
                        state = state,
                        light = (row + column) % 2 == 0,
                        unclear = square in unclear,
                        onStateChange = onStateChange,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

/**
 * One square: its piece, whether the read was unsure about it, and the three gestures it takes — a tap
 * for the brush, a long press to clear it, and a drag to move or delete the piece.
 */
@Composable
private fun SquareCell(
    square: Square,
    state: BoardEditorState,
    light: Boolean,
    unclear: Boolean,
    onStateChange: (BoardEditorState) -> Unit,
    modifier: Modifier = Modifier,
) {
    val piece = state.position.pieceAt(square)
    val description = if (unclear) unclearSquareDescription(square, piece) else squareDescription(square, piece)
    val isSelected = state.selected == square
    // What a tap will do, said to a screen reader before it is made: the brush decides it.
    val tapAction = stringResource(
        when (state.brush) {
            Brush.None -> R.string.editor_square_select_action
            Brush.Empty -> R.string.editor_square_clear_action
            is Brush.Placing -> R.string.editor_square_place_action
        },
    )
    val selection = if (isSelected) {
        Modifier.border(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        Modifier
    }

    // Where the piece is being dragged to, in pixels from where it stood: the piece follows the finger
    // so the owner can see what a drag is about to do before letting go.
    var drag by remember(square) { mutableStateOf(Offset.Zero) }
    var squareSize by remember(square) { mutableIntStateOf(0) }

    Box(
        modifier = modifier
            .onSizeChanged { squareSize = it.width }
            .background(if (light) BoardLightSquare else BoardDarkSquare)
            .then(selection)
            .combinedClickable(
                onClick = { onStateChange(state.tap(square)) },
                onLongClick = { onStateChange(state.clear(square)) },
                onClickLabel = tapAction,
                onLongClickLabel = stringResource(R.string.editor_square_clear_action),
            )
            .semantics {
                contentDescription = description
                selected = isSelected
            }
            .pointerInput(state, square, squareSize) {
                if (piece == null) return@pointerInput

                detectDragGestures(
                    onDragStart = { drag = Offset.Zero },
                    onDragCancel = { drag = Offset.Zero },
                    onDragEnd = {
                        val target = squareDraggedTo(
                            from = square,
                            drag = drag,
                            squareSize = squareSize.toFloat(),
                            orientation = state.orientation,
                        )
                        // Off the board is a delete: the piece is dragged out of the Position.
                        onStateChange(if (target == null) state.clear(square) else state.move(square, target))
                        drag = Offset.Zero
                    },
                ) { change, amount ->
                    change.consume()
                    drag += amount
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = pieceGlyph(piece),
            color = BoardPieceInk,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier
                .offset { IntOffset(drag.x.roundToInt(), drag.y.roundToInt()) }
                // The glyph is decoration: a screen reader hears the square once, as words.
                .clearAndSetSemantics {},
        )

        if (unclear) {
            Text(
                text = stringResource(R.string.editor_unclear_marker),
                color = BoardUnclearInk,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(2.dp)
                    .clearAndSetSemantics {},
            )
        }
    }
}

/** How many squares are still worth checking, and the way to the next one. */
@Composable
private fun UnclearLine(state: BoardEditorState, onStateChange: (BoardEditorState) -> Unit) {
    val unclear = state.unclearSquares
    val selected = state.selected

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (unclear.isNotEmpty()) {
            DescribedAction(
                label = R.string.editor_next_unclear_label,
                description = R.string.editor_next_unclear_description,
                onClick = { onStateChange(state.nextUnclear()) },
                outlined = true,
            )
        }

        Spacer(Modifier.weight(1f))

        Text(
            text = orientationCaption(
                state.orientation,
                whiteAtBottom = R.string.editor_orientation_white_at_bottom,
                whiteAtTop = R.string.editor_orientation_white_at_top,
            ),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.End,
        )
    }

    // A live region, so the square Next unclear moved to is announced rather than silently highlighted.
    val live = Modifier.semantics { liveRegion = LiveRegionMode.Polite }

    if (unclear.isEmpty()) {
        Text(
            text = stringResource(R.string.editor_no_unclear_squares),
            style = MaterialTheme.typography.bodySmall,
            modifier = live,
        )
    } else {
        Text(
            text = pluralStringResource(R.plurals.editor_unclear_squares, unclear.size, unclear.size),
            style = MaterialTheme.typography.bodySmall,
            modifier = live,
        )

        if (selected != null && selected in unclear) {
            Text(
                text = stringResource(R.string.editor_checking_square, selected.name),
                style = MaterialTheme.typography.bodySmall,
                modifier = live,
            )
        }
    }
}

/**
 * The brush: twelve pieces and the eraser. The chosen entry stays chosen, which is what makes placing
 * several of the same piece one pick instead of twelve.
 */
@Composable
private fun PiecePalette(state: BoardEditorState, onStateChange: (BoardEditorState) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(R.string.editor_palette_title),
            style = MaterialTheme.typography.labelMedium,
        )

        for (color in PieceColor.entries) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (type in PieceType.entries) {
                    val piece = Piece(color, type)
                    PaletteEntry(
                        piece = piece,
                        selected = state.brush == Brush.Placing(piece),
                        onClick = { onStateChange(state.choose(Brush.Placing(piece))) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        EmptyBrushEntry(
            selected = state.brush == Brush.Empty,
            onClick = { onStateChange(state.choose(Brush.Empty)) },
        )
    }
}

@Composable
private fun PaletteEntry(
    piece: Piece,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = palettePieceDescription(piece)
    val shape = RoundedCornerShape(6.dp)

    Box(
        modifier = modifier
            .height(PaletteEntryHeight)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = shape,
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = pieceGlyph(piece),
            color = BoardPieceInk,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
private fun EmptyBrushEntry(selected: Boolean, onClick: () -> Unit) {
    val description = stringResource(R.string.editor_palette_empty_description)
    val shape = RoundedCornerShape(6.dp)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(PaletteEntryHeight)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = shape,
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.editor_palette_empty_label),
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** The width and height of the coordinate strip around the board. */
private val CoordinateSize = 20.dp

/** A comfortable touch target, and short enough to leave the board the room it needs. */
private val PaletteEntryHeight = 48.dp
