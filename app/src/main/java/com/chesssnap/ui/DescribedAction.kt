package com.chesssnap.ui

import androidx.annotation.StringRes
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * A button whose label names it and whose content description says what pressing it does.
 *
 * A word such as "Flip" or "Retake" tells a screen reader what the button is called, not what will
 * happen; every control on Capture and Confirm says both.
 */
@Composable
internal fun DescribedAction(
    @StringRes label: Int,
    @StringRes description: Int,
    onClick: () -> Unit,
    outlined: Boolean = false,
    enabled: Boolean = true,
) {
    DescribedAction(
        label = label,
        description = stringResource(description),
        onClick = onClick,
        outlined = outlined,
        enabled = enabled,
    )
}

/** [DescribedAction] whose description is a sentence already, such as "Copy the FEN — …". */
@Composable
internal fun DescribedAction(
    @StringRes label: Int,
    description: String,
    onClick: () -> Unit,
    outlined: Boolean = false,
    enabled: Boolean = true,
) {
    val text = stringResource(label)
    val modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = description }

    if (outlined) {
        OutlinedButton(onClick = onClick, modifier = modifier, enabled = enabled) { Text(text) }
    } else {
        Button(onClick = onClick, modifier = modifier, enabled = enabled) { Text(text) }
    }
}
