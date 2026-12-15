package com.chesssnap.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * One entry of a choice the owner makes between named alternatives: White or Black to move in the
 * editor, White's first rank at the bottom or at the top on Confirm.
 *
 * The alternatives are named and the chosen one wears the board's own selection blue, so the state is
 * seen rather than read, and a screen reader hears each entry as a radio button that is selected or
 * not instead of a button whose label changes underneath it (ADR-0011). The group is the caller's: it
 * puts the entries in a `selectableGroup` so they are announced together, and lays them out so a large
 * system font wraps them rather than pushing one off the edge.
 */
@Composable
internal fun BoardChoice(
    @StringRes label: Int,
    @StringRes description: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    val described = stringResource(description)

    Box(
        modifier = modifier
            .heightIn(min = BoardChoiceHeight)
            .clip(shape)
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            )
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) BoardSelectionOnDark else MaterialTheme.colorScheme.outline,
                shape = shape,
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = described }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontWeight = if (selected) FontWeight.Bold else null,
        )
    }
}

/** The height a choice is at least: a comfortable touch target, at whatever size the label wraps to. */
private val BoardChoiceHeight = 48.dp
