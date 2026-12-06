package dev.browse.browser.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.browse.browser.data.vault.SaveProposal
import dev.browse.browser.ui.theme.ElevationLevels
import dev.browse.browser.ui.theme.Emphasized

/**
 * "Save password?" prompt, parked above the bottom bar like the fill offer.
 *
 * It asks instead of saving: the values arrived from the page, and a browser that quietly files
 * away whatever a form handed it is not one whose vault you would want to trust. The bar names
 * the site and the username so the answer is informed, says when it is replacing a password the
 * vault already had, and offers the two ways out — keep it, or never be asked about this site
 * again — next to a plain dismissal that decides nothing.
 *
 * A bar rather than a dialog for the same reason as [FillPasswordBar]: it belongs to the chrome,
 * it does not cover the page the user is about to leave, and dismissing it costs nothing.
 */
@Composable
fun SavePasswordBar(
    proposal: SaveProposal,
    onSave: () -> Unit,
    onNever: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        tonalElevation = ElevationLevels.level1,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.LockOpen,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = "Save password for ${proposal.host}?",
                    style = Emphasized.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        append(proposal.username.ifBlank { "No username" })
                        if (proposal.updating) append(" · replaces the saved password")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onNever) { Text("Never") }
            TextButton(onClick = onSave) { Text("Save") }
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Dismiss password prompt",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
