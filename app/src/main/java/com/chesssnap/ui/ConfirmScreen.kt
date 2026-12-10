package com.chesssnap.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import com.chesssnap.recognition.Orientation
import com.chesssnap.recognition.RecognitionResult
import com.chesssnap.recognition.Scan
import com.chesssnap.recognition.UnclearSquares
import com.chesssnap.scan.other
import com.chesssnap.scan.proposedBoard
import com.chesssnap.scan.turnedTo

/**
 * Confirm board (wireframe 2 in `app/docs/design/screens.md`): what the Scan produced, and what the
 * owner can do about it.
 *
 * The three Recognition results have three bodies. A Board Read shows the photo with the detected
 * board outlined and the grid drawn over it, the way round it is being read, and how many squares
 * were unclear; Rotate and Flip turn the board, and Use board hands on the board as it is shown.
 * No Board Found and Unreadable Board say plainly which failure this was and offer Retake and Choose
 * another. The composer is given the Scan and the result rather than producing either: reading the
 * board is behind [com.chesssnap.recognition.BoardRecogniser] and nothing here knows how it happened.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfirmScreen(
    scan: Scan,
    result: RecognitionResult,
    onUseBoard: (RecognitionResult.BoardRead) -> Unit,
    onRetake: () -> Unit,
    onChooseAnother: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.confirm_title)) })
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
                    modifier = Modifier.weight(1f),
                )

                RecognitionResult.UnreadableBoard -> FailureBody(
                    message = stringResource(R.string.confirm_unreadable_board_message),
                    onRetake = onRetake,
                    onChooseAnother = onChooseAnother,
                    modifier = Modifier.weight(1f),
                )

                is RecognitionResult.BoardRead -> BoardReadBody(
                    scan = scan,
                    board = result,
                    onUseBoard = onUseBoard,
                    onRetake = onRetake,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** No Board Found or Unreadable Board: what happened, then the two ways to try again. */
@Composable
private fun FailureBody(
    message: String,
    onRetake: () -> Unit,
    onChooseAnother: () -> Unit,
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
 * A Board Read: the photo with what was read drawn on it, the way round it is being read, how many
 * squares need checking, and the two things to do with it.
 */
@Composable
private fun BoardReadBody(
    scan: Scan,
    board: RecognitionResult.BoardRead,
    onUseBoard: (RecognitionResult.BoardRead) -> Unit,
    onRetake: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The proposal is made once per read; Rotate and Flip turn it from there, and Use board hands on
    // whatever is showing rather than the read as it arrived.
    var shown by remember(board) { mutableStateOf(proposedBoard(board)) }
    val unclear = UnclearSquares.count(shown.squares)
    // Orientation has two values, and a board seen from the other side is the same board half a turn
    // round: Rotate and Flip are one correction under the two words owners reach for (ADR-0009).
    val turnTheBoard: () -> Unit = { shown = shown.turnedTo(shown.orientation.other) }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ScanBoardPhoto(scan = scan, board = shown, modifier = Modifier.fillMaxWidth().weight(1f))

        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            DescribedAction(
                label = R.string.confirm_rotate_label,
                description = R.string.confirm_rotate_description,
                onClick = turnTheBoard,
                outlined = true,
            )
            DescribedAction(
                label = R.string.confirm_flip_label,
                description = R.string.confirm_flip_description,
                onClick = turnTheBoard,
                outlined = true,
            )
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = orientationCaption(shown.orientation),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(4.dp))

        Text(
            text = pluralStringResource(R.plurals.confirm_unclear_squares, unclear, unclear),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(16.dp))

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

/** Which way round the board is being read, said in the same words the squares are laid out in. */
@Composable
private fun orientationCaption(orientation: Orientation): String = stringResource(
    when (orientation) {
        Orientation.WHITE_AT_BOTTOM -> R.string.confirm_orientation_white_at_bottom
        Orientation.WHITE_AT_TOP -> R.string.confirm_orientation_white_at_top
    },
)
