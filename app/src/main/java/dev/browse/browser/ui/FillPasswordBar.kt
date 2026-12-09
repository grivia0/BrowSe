package dev.browse.browser.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.browse.browser.data.vault.Credential
import dev.browse.browser.ui.theme.ElevationLevels
import dev.browse.browser.ui.theme.Emphasized

/**
 * "Fill password" offer, parked above the bottom bar.
 *
 * A bar rather than a popup over the form: the page's own markup decides where its fields sit,
 * so anything BrowSe drew inside the document would land in the wrong place on half the web.
 * The bar sits in the chrome, where it is always legible, and it names the site — the visible
 * proof that the origin check picked this page.
 *
 * One matching login fills straight from the bar; several open a short list, because picking a
 * username is the user's decision and not something to guess.
 *
 * When the user turned on "sign in after filling", the button reads `Fill & sign in` instead of
 * `Fill`: pressing is still the user's action, only the press *inside the page* happens for them,
 * and the difference is worth showing. The picker keeps its neutral `Choose`, because which login
 * to use is the question at that point.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FillPasswordBar(
    offer: FillOffer,
    onFill: (Credential) -> Unit,
    onDismiss: () -> Unit,
    /**
     * The user asked fills to sign in too, so the button says so before it is pressed: this bar is
     * the last place the decision can still be changed.
     */
    submitAfterFill: Boolean = false,
) {
    var choosing by remember { mutableStateOf(false) }
    val single = offer.credentials.singleOrNull()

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
                Icons.Filled.Lock,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = if (single != null) {
                        "Fill password for ${offer.host}"
                    } else {
                        "${offer.credentials.size} saved logins for ${offer.host}"
                    },
                    style = Emphasized.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (single != null) {
                    Text(
                        text = single.displayTitle +
                            single.username.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            TextButton(
                onClick = {
                    if (single != null) onFill(single) else choosing = true
                },
            ) {
                Text(
                    when {
                        single == null -> "Choose"
                        submitAfterFill -> "Fill & sign in"
                        else -> "Fill"
                    }
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Dismiss password offer",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }

    if (choosing) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { choosing = false }, sheetState = sheetState) {
            Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Text(
                    text = "Fill password for ${offer.host}",
                    style = Emphasized.titleMedium,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
                )
                HorizontalDivider(Modifier.padding(bottom = 4.dp))
                offer.credentials.forEach { credential ->
                    ListItem(
                        headlineContent = {
                            Text(credential.displayTitle, style = Emphasized.bodyLarge)
                        },
                        supportingContent = credential.username.takeIf { it.isNotBlank() }?.let {
                            { Text(it, style = MaterialTheme.typography.bodyMedium) }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.fillMaxWidth().clickable {
                            choosing = false
                            onFill(credential)
                        },
                    )
                }
            }
        }
    }
}
