package com.chesssnap.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.chesssnap.R
import com.chesssnap.licence.LicenceNotice
import com.chesssnap.licence.NoticeMarkup
import com.chesssnap.licence.NoticeRunKind
import com.chesssnap.licence.readLicenceNotice

/**
 * Licence notices: the third-party components and the models the app ships, with their licences and
 * where they came from.
 *
 * The screen renders the committed notice itself — `app/docs/THIRD-PARTY-NOTICES.md`, copied into
 * assets by the build — so the app cannot show a list that disagrees with the repository, and CI
 * fails the build when the committed file no longer matches the resolved dependency graph. Only the
 * parts the document is written in are understood: headings, paragraphs, list items and the
 * component table. Nothing here knows which libraries there are.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicenceNoticeScreen(
    notice: LicenceNotice,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val backDescription = stringResource(R.string.licence_notice_back_description)

    // System back leaves the notice rather than the app, the same as the Back button does.
    BackHandler { onBack() }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.licence_notice_title)) },
                navigationIcon = {
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.semantics { contentDescription = backDescription },
                    ) {
                        Text(stringResource(R.string.licence_notice_back_label))
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { NoticeHeading(notice.title, level = 1) }
            items(notice.blocks) { block -> NoticeBlock(block) }
        }
    }
}

/** The notice the app ships with, read once from the asset `:app:syncLicenceNotice` puts there. */
@Composable
fun rememberLicenceNotice(): LicenceNotice {
    val context = LocalContext.current
    return remember(context) { LicenceNotice.parse(readLicenceNotice(context)) }
}

@Composable
private fun NoticeBlock(block: LicenceNotice.Block) {
    when (block) {
        is LicenceNotice.Block.Heading -> NoticeHeading(block.text, block.level)
        is LicenceNotice.Block.Paragraph -> NoticeText(block.text, MaterialTheme.typography.bodyMedium)

        is LicenceNotice.Block.ListItems -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            block.items.forEach { item ->
                Row {
                    NoticeText(item.marker, MaterialTheme.typography.bodyMedium)
                    NoticeText(
                        item.text,
                        MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = 8.dp).weight(1f),
                    )
                }
            }
        }

        is LicenceNotice.Block.Table -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NoticeText(
                block.header.joinToString(" · "),
                MaterialTheme.typography.labelMedium,
                muted = true,
            )
            block.rows.forEach { row ->
                NoticeText(row.joinToString(" · "), MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun NoticeHeading(text: String, level: Int) {
    val style = when (level) {
        1 -> MaterialTheme.typography.headlineSmall
        2 -> MaterialTheme.typography.titleLarge
        3 -> MaterialTheme.typography.titleMedium
        else -> MaterialTheme.typography.titleSmall
    }
    Text(text = text, style = style)
}

@Composable
private fun NoticeText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    muted: Boolean = false,
) {
    Text(
        text = annotated(text),
        style = style,
        color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

/** The document's inline markup, styled: code in monospace, emphasis a little heavier. */
private fun annotated(text: String): AnnotatedString = buildAnnotatedString {
    NoticeMarkup.runs(text).forEach { run ->
        when (run.kind) {
            NoticeRunKind.Plain -> append(run.text)
            NoticeRunKind.Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(run.text) }
            NoticeRunKind.Emphasis -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(run.text) }
        }
    }
}
