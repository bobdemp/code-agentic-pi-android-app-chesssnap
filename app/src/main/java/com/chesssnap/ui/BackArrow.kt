package com.chesssnap.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * The way back every screen puts in its top bar: one arrow, mirrored where the language reads the
 * other way, named for a screen reader by [description] and saying nothing on screen.
 *
 * "Back" is a word the app no longer writes as a button: the arrow is the control, and only the
 * description says where it goes. One composable rather than a copy on every screen, so the app has
 * one back control and it cannot drift.
 */
@Composable
internal fun BackArrow(description: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
    }
}
