package dev.browse.browser.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.browse.browser.ui.theme.ElevationLevels

/**
 * The toolbar address field, styled as a contained M3 search bar.
 *
 * Unfocused it shows the compact form (host only unless "show full URL" is on); focusing
 * it swaps to the full URL with everything selected, like Chrome.
 *
 * The trailing close button ends the search: it discards the draft and drops focus, so the
 * container collapses back to the page's address and the keyboard goes away. Tapping anywhere
 * else — the page, the bottom bar — does the same through [Modifier.dismissTextFocusOnTap].
 *
 * Measurements follow the search component: a 56dp container with fully rounded corners that
 * keeps its shape in both states, 16dp leading padding with a 4dp gap before the label, "body
 * large" label type, and the `surface container high` role so it reads as a separate surface
 * from the app bar behind it. The container carries elevation, which is what makes it float
 * over the page instead of looking like a tinted strip.
 */
@Composable
fun AddressBar(
    fullUrl: String?,
    display: String,
    placeholder: String,
    onGo: (String) -> Unit,
    modifier: Modifier = Modifier,
    onFocusChange: (Boolean) -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(TextFieldValue(display)) }
    val focusManager = LocalFocusManager.current

    val secure = fullUrl?.startsWith("https://") == true
    val icon = if (secure) Icons.Filled.Lock else Icons.Filled.Public

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = ElevationLevels.level3,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BasicTextField(
                value = if (focused) draft else TextFieldValue(display),
                onValueChange = {
                    draft = it
                    focused = true
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(
                    onGo = {
                        focusManager.clearFocus()
                        if (draft.text.isNotBlank()) onGo(draft.text)
                    },
                ),
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp, end = 4.dp)
                    .onFocusChanged { state ->
                        if (state.isFocused && !focused) {
                            val text = fullUrl.orEmpty()
                            draft = TextFieldValue(text, selection = TextRange(0, text.length))
                        }
                        if (focused != state.isFocused) onFocusChange(state.isFocused)
                        focused = state.isFocused
                    }
                    .semantics { contentDescription = "Address and search bar" },
                decorationBox = { inner ->
                    Box {
                        if (!focused && display.isEmpty()) {
                            Text(
                                placeholder,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                },
            )
            // The clear button's slot is always reserved: adding it on focus would re-measure
            // the toolbar and resize the WebView behind it, which flashes its background.
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                if (focused) {
                    IconButton(
                        onClick = {
                            // Closing, not clearing: the draft is dropped and focus released so
                            // the field falls back to the compact address and the IME closes.
                            draft = TextFieldValue("")
                            focusManager.clearFocus()
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Close search",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
