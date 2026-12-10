package com.chesssnap.licence

import android.content.Context

/**
 * The name the committed notice ships under. `:app:syncLicenceNotice` copies
 * `app/docs/THIRD-PARTY-NOTICES.md` into assets at build time, so the screen shows the bytes the
 * repository records rather than a second copy that could drift away from them.
 */
const val LICENCE_NOTICE_ASSET = "THIRD-PARTY-NOTICES.md"

fun readLicenceNotice(context: Context): String =
    context.assets.open(LICENCE_NOTICE_ASSET).bufferedReader().use { it.readText() }
