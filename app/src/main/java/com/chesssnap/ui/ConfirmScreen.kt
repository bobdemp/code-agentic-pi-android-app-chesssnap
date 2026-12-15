package com.chesssnap.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chesssnap.R
import com.chesssnap.recognition.BoardQuad
import com.chesssnap.recognition.Orientation
import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.Scan
import com.chesssnap.recognition.UnclearSquares
import com.chesssnap.recognition.insetOutline
import com.chesssnap.scan.proposedBoard
import com.chesssnap.scan.turnedTo

/**
 * Confirm board (wireframe 2 in `app/docs/design/screens.md`): what the Scan produced, and what the
 * owner can do about it.
 *
 * The three Recognition results have three bodies. A Board Read shows the photo with the detected
 * board outlined and the grid drawn over it, the way round it is being read as a choice between the
 * two readings, and how many squares were unclear; Use board hands on the board as it is shown.
 * No Board Found and Unreadable Board say plainly which failure this was and offer Retake and Choose
 * another. Every body also offers Adjust board (ADR-0013): the owner moves the outline onto the board
 * and the Scan is read again inside it, which is the way back from a board the Recogniser placed
 * wrongly or could not find at all. The composer is given the Scan and the result rather than
 * producing either: reading the board is behind [com.chesssnap.recognition.BoardRecogniser] and
 * nothing here knows how it happened.
 *
 * The top bar's arrow is the way back to the photo: the same place Retake goes, so a Scan that is not
 * the one wanted costs one press from any of the three bodies.
 *
 * [standInBoard] is the build's state, not the read's (ADR-0010): a build that carries no recogniser
 * weights answers every Scan with the scripted board, and a Board Read has no field to say so
 * (ADR-0007), so the screen says it in words over the board it shows — a mis-provisioned app must not
 * look like a recogniser that reads nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfirmScreen(
    scan: Scan,
    result: RecognitionResult,
    standInBoard: Boolean,
    onUseBoard: (RecognitionResult.BoardRead) -> Unit,
    onRetake: () -> Unit,
    onChooseAnother: () -> Unit,
    onAdjust: (BoardQuad) -> Unit,
    modifier: Modifier = Modifier,
) {
    val backDescription = stringResource(R.string.confirm_back_description)

    // System back leaves Confirm for Capture, the same as the arrow does: there is nothing behind this
    // screen but the photo it was read from, and another one is a press away.
    BackHandler { onRetake() }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.confirm_title)) },
                navigationIcon = {
                    BackArrow(description = backDescription, onClick = onRetake)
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
            when (result) {
                RecognitionResult.NoBoardFound -> FailureBody(
                    message = stringResource(R.string.confirm_no_board_message),
                    onRetake = onRetake,
                    onChooseAnother = onChooseAnother,
                    onAdjust = onAdjust,
                    modifier = Modifier.weight(1f),
                )

                RecognitionResult.UnreadableBoard -> FailureBody(
                    message = stringResource(R.string.confirm_unreadable_board_message),
                    onRetake = onRetake,
                    onChooseAnother = onChooseAnother,
                    onAdjust = onAdjust,
                    modifier = Modifier.weight(1f),
                )

                is RecognitionResult.BoardRead -> BoardReadBody(
                    scan = scan,
                    board = result,
                    standInBoard = standInBoard,
                    onUseBoard = onUseBoard,
                    onRetake = onRetake,
                    onAdjust = onAdjust,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * No Board Found or Unreadable Board: what happened, then the ways to try again.
 *
 * Adjust board starts from an outline inset a tenth of the photo, because there is no read to propose
 * one: the owner drags its corners onto the board they can see.
 */
@Composable
private fun FailureBody(
    message: String,
    onRetake: () -> Unit,
    onChooseAnother: () -> Unit,
    onAdjust: (BoardQuad) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(24.dp))

        DescribedAction(
            label = R.string.confirm_adjust_label,
            description = R.string.confirm_adjust_description,
            onClick = { onAdjust(insetOutline(ADJUST_START_MARGIN)) },
            outlined = true,
        )

        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            DescribedAction(
                label = R.string.confirm_retake_label,
                description = R.string.confirm_retake_description,
                onClick = onRetake,
                outlined = true,
            )
            DescribedAction(
                label = R.string.confirm_choose_another_label,
                description = R.string.confirm_choose_another_description,
                onClick = onChooseAnother,
                outlined = true,
            )
        }
    }
}

/**
 * A Board Read: the photo with what was read drawn on it, the two readings of the Orientation the owner
 * chooses between, how many squares need checking, and the things to do with it.
 */
@Composable
private fun BoardReadBody(
    scan: Scan,
    board: RecognitionResult.BoardRead,
    standInBoard: Boolean,
    onUseBoard: (RecognitionResult.BoardRead) -> Unit,
    onRetake: () -> Unit,
    onAdjust: (BoardQuad) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The proposal is made once per read; the owner chooses the other reading from there, and Use board
    // hands on whatever is showing rather than the read as it arrived.
    var shown by remember(board) { mutableStateOf(proposedBoard(board)) }
    val unclear = UnclearSquares.count(shown.squares)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Where the owner checks the read, so a build that read nothing says so here rather than
        // nowhere: the board underneath is the fake's scripted one, and the owner has to know.
        if (standInBoard) {
            Text(
                text = stringResource(R.string.confirm_stand_in_board_notice),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
        }

        ScanBoardPhoto(scan = scan, board = shown, modifier = Modifier.fillMaxWidth().weight(1f))

        Spacer(Modifier.height(12.dp))

        OrientationChoice(
            orientation = shown.orientation,
            onChoose = { shown = shown.turnedTo(it) },
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = pluralStringResource(R.plurals.confirm_unclear_squares, unclear, unclear),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(16.dp))

        // Adjusting starts from the outline that is showing: the owner moves the corners that landed
        // wrongly rather than building an outline from nothing.
        DescribedAction(
            label = R.string.confirm_adjust_label,
            description = R.string.confirm_adjust_description,
            onClick = { onAdjust(shown.quad) },
            outlined = true,
        )

        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            DescribedAction(
                label = R.string.confirm_retake_label,
                description = R.string.confirm_retake_description,
                onClick = onRetake,
                outlined = true,
            )
            DescribedAction(
                label = R.string.confirm_use_board_label,
                description = R.string.confirm_use_board_description,
                onClick = { onUseBoard(shown) },
            )
        }

        Spacer(Modifier.height(16.dp))
    }
}

/**
 * Which way round the board is read, offered as the two readings there are rather than as a word for
 * turning it. The chosen one wears the board's selection blue and is announced as selected, so what the
 * screen says the read is, is a state the owner can see and change instead of a sentence beside two
 * controls that only re-worded it (Issue #54, ADR-0009).
 */
@Composable
private fun OrientationChoice(
    orientation: Orientation,
    onChoose: (Orientation) -> Unit,
    modifier: Modifier = Modifier,
) {
    // A FlowRow, so a large system font wraps the two readings onto a second line rather than pushing
    // one off the edge of the screen.
    FlowRow(
        modifier = modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BoardChoice(
            label = R.string.confirm_orientation_white_at_bottom_label,
            description = R.string.confirm_orientation_white_at_bottom_description,
            selected = orientation == Orientation.WHITE_AT_BOTTOM,
            onClick = { onChoose(Orientation.WHITE_AT_BOTTOM) },
        )
        BoardChoice(
            label = R.string.confirm_orientation_white_at_top_label,
            description = R.string.confirm_orientation_white_at_top_description,
            selected = orientation == Orientation.WHITE_AT_TOP,
            onClick = { onChoose(Orientation.WHITE_AT_TOP) },
        )
    }
}

/** How far in from the photo's edge Adjust starts when no board was read: a tenth. */
private const val ADJUST_START_MARGIN = 0.1f
