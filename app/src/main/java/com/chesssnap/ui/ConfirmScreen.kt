package com.chesssnap.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chesssnap.R
import com.chesssnap.recognition.RecognitionResult

/**
 * Confirm board (wireframe 2 in `app/docs/design/screens.md`): what the Scan produced, and what the
 * owner can do about it.
 *
 * The three Recognition results have three bodies. A Board Read shows the board and offers "Use
 * board"; No Board Found and Unreadable Board say plainly which failure this was and offer Retake and
 * Choose another. The composer is given the result rather than producing one: reading the board is
 * behind [com.chesssnap.recognition.BoardRecogniser] and nothing here knows how it happened.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfirmScreen(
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
            ConfirmAction(
                label = R.string.confirm_retake_label,
                description = R.string.confirm_retake_description,
                onClick = onRetake,
                outlined = true,
            )
            ConfirmAction(
                label = R.string.confirm_choose_another_label,
                description = R.string.confirm_choose_another_description,
                onClick = onChooseAnother,
                outlined = true,
            )
        }
    }
}

/** A Board Read: the board itself, which way round it was read, and the two things to do with it. */
@Composable
private fun BoardReadBody(
    board: RecognitionResult.BoardRead,
    onUseBoard: (RecognitionResult.BoardRead) -> Unit,
    onRetake: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoardReadPreview(board = board, modifier = Modifier.fillMaxWidth())

        Spacer(Modifier.height(8.dp))

        Text(
            text = orientationCaption(board.orientation),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.weight(1f))

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            ConfirmAction(
                label = R.string.confirm_retake_label,
                description = R.string.confirm_retake_description,
                onClick = onRetake,
                outlined = true,
            )
            ConfirmAction(
                label = R.string.confirm_use_board_label,
                description = R.string.confirm_use_board_description,
                onClick = { onUseBoard(board) },
            )
        }

        Spacer(Modifier.height(16.dp))
    }
}

/**
 * One of the Confirm screen's controls: its label, and a content description that says what pressing
 * it does rather than only how it is named.
 */
@Composable
private fun ConfirmAction(
    label: Int,
    description: Int,
    onClick: () -> Unit,
    outlined: Boolean = false,
) {
    val text = stringResource(label)
    val spoken = stringResource(description)
    val modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = spoken }

    if (outlined) {
        OutlinedButton(onClick = onClick, modifier = modifier) { Text(text) }
    } else {
        Button(onClick = onClick, modifier = modifier) { Text(text) }
    }
}
