package com.chesssnap.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.chesssnap.R
import com.chesssnap.core.Position
import com.chesssnap.export.ExportActions
import com.chesssnap.export.ExportPayload
import com.chesssnap.export.Exports
import com.chesssnap.export.Notation

/**
 * Export (wireframe 5 in `app/docs/design/screens.md`): the Position in both notations, in full, before
 * it leaves the phone.
 *
 * The FEN and the PGN are shown whole — the screen scrolls rather than truncating, because the owner
 * has to be able to check what is about to leave. Each is offered on its own: Copy puts that payload
 * on the clipboard and Share opens the system share sheet on it, and neither notation is needed to
 * reach the other. What leaves is the very [ExportPayload] the screen displayed, so nothing can be
 * shortened, re-encoded or reformatted between the two.
 *
 * A Position is only shown here, never judged: an Illegal Position exports like any other, since a
 * deliberately constructed position is still its owner's to export (ADR-0002).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportScreen(
    position: Position,
    onBack: () -> Unit,
    onShowLicenceNotice: () -> Unit,
    modifier: Modifier = Modifier,
    actions: ExportActions = rememberExportActions(),
) {
    val payloads = remember(position) { Exports.of(position) }
    val backDescription = stringResource(R.string.export_back_description)
    val licenceDescription = stringResource(R.string.licence_notice_action_description)

    BackHandler { onBack() }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.export_title)) },
                navigationIcon = {
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.semantics { contentDescription = backDescription },
                    ) {
                        Text(stringResource(R.string.export_back_label))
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
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            for (payload in payloads) {
                ExportSection(
                    payload = payload,
                    onCopy = actions::copy,
                    onShare = actions::share,
                )
            }

            // The notice is part of what the app ships, not part of a Position: it is reachable from
            // here as well as from Capture, and reading it leaves the Position as it was.
            TextButton(
                onClick = onShowLicenceNotice,
                modifier = Modifier.semantics { contentDescription = licenceDescription },
            ) {
                Text(stringResource(R.string.licence_notice_action_label))
            }
        }
    }
}

/** One notation: what it is, the payload itself, and the two ways it can leave. */
@Composable
private fun ExportSection(
    payload: ExportPayload,
    onCopy: (ExportPayload) -> Unit,
    onShare: (ExportPayload) -> Unit,
) {
    val notation = payload.notation.name
    val title = when (payload.notation) {
        Notation.FEN -> R.string.export_fen_title
        Notation.PGN -> R.string.export_pgn_title
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = stringResource(title), style = MaterialTheme.typography.titleMedium)

        // The payload's own text is the semantics: a screen reader must be able to read exactly what
        // leaves, so nothing here replaces it with a summary.
        Surface(
            shape = RoundedCornerShape(6.dp),
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = payload.text,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.padding(12.dp),
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DescribedAction(
                label = R.string.export_copy_label,
                description = stringResource(R.string.export_copy_description, notation),
                onClick = { onCopy(payload) },
                outlined = true,
            )
            DescribedAction(
                label = R.string.export_share_label,
                description = stringResource(R.string.export_share_description, notation),
                onClick = { onShare(payload) },
            )
        }
    }
}

/**
 * The clipboard and share sheet the app leaves through, on the screen's own context. It is what
 * [ChessSnapApp] passes by default, so the whole app can be given a recorder in a device test.
 */
@Composable
internal fun rememberExportActions(): ExportActions {
    val context = LocalContext.current
    return remember(context) { ExportActions(context) }
}
