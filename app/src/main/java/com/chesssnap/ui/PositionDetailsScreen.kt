package com.chesssnap.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.chesssnap.R
import com.chesssnap.core.CastlingRight
import com.chesssnap.core.Color as PieceColor
import com.chesssnap.core.IllegalPositionWarnings
import com.chesssnap.core.Position
import com.chesssnap.core.Square
import com.chesssnap.editor.EnPassantTargets
import com.chesssnap.editor.MoveCounters

/**
 * Position details (wireframe 4 in `app/docs/design/screens.md`): the fields a photograph cannot show,
 * declared by the owner.
 *
 * Side to move, the four castling rights, the en passant target and both move counters are all here,
 * starting at the empty FEN values `w - - 0 1` rather than at a guess (ADR-0002). Every control edits
 * the one Position the editor holds, so what is declared here is what FEN and PGN carry — the screen
 * is handed the Position and hands a changed one back, and it knows nothing of the editor's brush, its
 * Confidences or the way round the board is shown.
 *
 * An Illegal Position is advised about at the foot of the form and changes nothing else: a Correction
 * passes through illegal states constantly and a deliberately constructed position is still its
 * owner's to export, so Done and Export stay usable (ADR-0002, ADR-0012).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PositionDetailsScreen(
    position: Position,
    onPositionChange: (Position) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val backDescription = stringResource(R.string.position_details_back_description)

    // Done and the way back are one action: every declaration is applied as it is made, so there is
    // nothing here to cancel.
    BackHandler { onDone() }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.position_details_title)) },
                navigationIcon = {
                    TextButton(
                        onClick = onDone,
                        modifier = Modifier.semantics { contentDescription = backDescription },
                    ) {
                        Text(stringResource(R.string.position_details_back_label))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SideToMoveSection(position, onPositionChange)
            CastlingRightsSection(position, onPositionChange)
            EnPassantSection(position, onPositionChange)
            MoveCountersSection(position, onPositionChange)
            IllegalPositionAdvisory(position)

            DescribedAction(
                label = R.string.position_details_done_label,
                description = R.string.position_details_done_description,
                onClick = onDone,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun SideToMoveSection(position: Position, onPositionChange: (Position) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(stringResource(R.string.position_details_side_to_move_title))

        Column(Modifier.selectableGroup()) {
            for (colour in PieceColor.entries) {
                val label = stringResource(
                    when (colour) {
                        PieceColor.WHITE -> R.string.position_details_white_label
                        PieceColor.BLACK -> R.string.position_details_black_label
                    },
                )
                ChoiceRow(
                    label = label,
                    description = stringResource(R.string.position_details_side_to_move_description, label),
                    selected = position.sideToMove == colour,
                    onClick = { onPositionChange(position.copy(sideToMove = colour)) },
                )
            }
        }
    }
}

@Composable
private fun CastlingRightsSection(position: Position, onPositionChange: (Position) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(stringResource(R.string.position_details_castling_title))

        Column {
            for (right in CastlingRight.entries) {
                val label = stringResource(castlingLabel(right))
                CastlingRow(
                    label = label,
                    description = stringResource(R.string.position_details_castling_description, label),
                    granted = right in position.castlingRights,
                    onGrantedChange = { granted ->
                        onPositionChange(
                            position.copy(
                                castlingRights = if (granted) {
                                    position.castlingRights + right
                                } else {
                                    position.castlingRights - right
                                },
                            ),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun EnPassantSection(position: Position, onPositionChange: (Position) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionTitle(stringResource(R.string.position_details_en_passant_title))

        ChoiceRow(
            label = stringResource(R.string.position_details_en_passant_none_label),
            description = stringResource(R.string.position_details_en_passant_none_description),
            selected = position.enPassantTarget == null,
            onClick = { onPositionChange(position.copy(enPassantTarget = null)) },
        )

        EnPassantTargetPicker(
            target = position.enPassantTarget,
            onTargetChange = { square -> onPositionChange(position.copy(enPassantTarget = square)) },
        )
    }
}

/** None is a choice of its own; a target is one of the sixteen squares a pawn has just crossed. */
@Composable
private fun EnPassantTargetPicker(target: Square?, onTargetChange: (Square) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val none = stringResource(R.string.position_details_en_passant_none_label)
    val label = target?.name ?: stringResource(R.string.position_details_en_passant_square_label)
    val description = stringResource(
        R.string.position_details_en_passant_change_description,
        target?.name ?: none,
    )

    Box {
        OutlinedButton(
            onClick = { open = true },
            modifier = Modifier.semantics { contentDescription = description },
        ) {
            Text(label)
        }

        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (square in EnPassantTargets.squares) {
                val squareDescription = stringResource(
                    R.string.position_details_en_passant_square_description,
                    square.name,
                )
                DropdownMenuItem(
                    text = { Text(square.name) },
                    onClick = {
                        onTargetChange(square)
                        open = false
                    },
                    modifier = Modifier.semantics { contentDescription = squareDescription },
                )
            }
        }
    }
}

@Composable
private fun MoveCountersSection(position: Position, onPositionChange: (Position) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MoveCounterField(
            label = stringResource(R.string.position_details_halfmove_clock_label),
            description = stringResource(R.string.position_details_halfmove_clock_description),
            count = position.halfmoveClock,
            read = MoveCounters::halfmoveClock,
            onDeclare = { clock -> onPositionChange(position.copy(halfmoveClock = clock)) },
        )

        MoveCounterField(
            label = stringResource(R.string.position_details_fullmove_number_label),
            description = stringResource(R.string.position_details_fullmove_number_description),
            count = position.fullmoveNumber,
            read = MoveCounters::fullmoveNumber,
            onDeclare = { number -> onPositionChange(position.copy(fullmoveNumber = number)) },
        )
    }
}

/**
 * One move counter: the number the Position holds, and the text the owner is typing towards one.
 *
 * The text is kept locally so an empty field, or a digit typed before the number it belongs to, is not
 * thrown away mid-edit. Text that is not a counter declares nothing and stays as it was typed; text
 * that is one is declared and shown as the number it states, so `01` becomes `1` the moment it is
 * accepted. The number in the field, the number in the Position and the number in the FEN are thus one
 * number, whichever spelling of it was typed.
 *
 * [read] is the counter rule the field obeys ([MoveCounters]); [onDeclare] is only ever handed a
 * counter, so the Position is never asked to hold one it refuses.
 */
@Composable
private fun MoveCounterField(
    label: String,
    description: String,
    count: Int,
    read: (String) -> Int?,
    onDeclare: (Int) -> Unit,
) {
    var text by remember(count) { mutableStateOf(count.toString()) }

    OutlinedTextField(
        value = text,
        onValueChange = { typed ->
            val declared = read(typed)
            text = declared?.toString() ?: typed
            declared?.let(onDeclare)
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = description },
    )
}

@Composable
private fun IllegalPositionAdvisory(position: Position) {
    val warnings = remember(position) { IllegalPositionWarnings.of(position) }
    if (warnings.isEmpty()) return

    Text(
        text = stringResource(
            R.string.position_details_illegal_advisory,
            warnings.joinToString("; ") { it.message },
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** One option in a group: the radio is decoration, and the row is the single thing a screen reader meets. */
@Composable
private fun ChoiceRow(label: String, description: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, modifier = Modifier.clearAndSetSemantics {})
        Spacer(Modifier.width(12.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** One castling right: granted means the king and that rook may still castle. */
@Composable
private fun CastlingRow(
    label: String,
    description: String,
    granted: Boolean,
    onGrantedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = granted, role = Role.Checkbox, onValueChange = onGrantedChange)
            .semantics { contentDescription = description }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = granted, onCheckedChange = null, modifier = Modifier.clearAndSetSemantics {})
        Spacer(Modifier.width(12.dp))
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}

@StringRes
private fun castlingLabel(right: CastlingRight): Int = when (right) {
    CastlingRight.WHITE_KING_SIDE -> R.string.position_details_white_king_side_label
    CastlingRight.WHITE_QUEEN_SIDE -> R.string.position_details_white_queen_side_label
    CastlingRight.BLACK_KING_SIDE -> R.string.position_details_black_king_side_label
    CastlingRight.BLACK_QUEEN_SIDE -> R.string.position_details_black_queen_side_label
}
