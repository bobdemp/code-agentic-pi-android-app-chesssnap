package com.chesssnap.export

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import com.chesssnap.R

/**
 * What an Export leaves through: the clipboard, and the Android share sheet.
 *
 * Both carry the payload's [ExportPayload.text] exactly as Export displayed it, and nothing is written
 * on the way out — no file, no `FileProvider`, no cache directory — so the two notations leave the
 * phone as text and only as text. The app uploads nothing: it holds no `INTERNET` permission at all
 * (ADR-0003).
 *
 * [launch] is how the chooser leaves: the app hands it to the Activity it is composed in, and a screen
 * test hands it a recorder, so the Intent's payload can be asserted without opening a chooser the test
 * could not inspect.
 */
class ExportActions(
    private val context: Context,
    private val launch: (Intent) -> Unit = { intent -> context.startActivity(intent) },
) {

    /** The clipboard now holds [payload]'s text, whole, and nothing else. */
    fun copy(payload: ExportPayload) {
        val clip = ClipData.newPlainText(
            context.getString(R.string.export_clip_label, payload.notation.name),
            payload.text,
        )
        // Every Android device has a clipboard, so a missing service is a broken platform rather than a
        // case to hide behind a Copy button that silently copies nothing.
        checkNotNull(context.getSystemService(ClipboardManager::class.java)).setPrimaryClip(clip)
    }

    /** The system share sheet opens on [payload], carrying its text unmodified. */
    fun share(payload: ExportPayload) = launch(shareIntent(context, payload))
}

/** The chooser the share sheet opens: one `ACTION_SEND` of plain text, and that text is the payload. */
internal fun shareIntent(context: Context, payload: ExportPayload): Intent = Intent.createChooser(
    Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, payload.text)
    },
    context.getString(R.string.export_share_chooser_title, payload.notation.name),
)
