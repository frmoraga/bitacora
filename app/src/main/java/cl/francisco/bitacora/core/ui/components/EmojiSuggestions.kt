package cl.francisco.bitacora.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cl.francisco.bitacora.R
import cl.francisco.bitacora.core.ui.theme.BitacoraTheme

/**
 * Emojis to pick with one tap under an emoji field, without switching keyboards (SPEC §16).
 * Old ones on purpose, so that Android 8 shows them too.
 */
val SUGGESTED_EMOJIS = listOf(
    "🏠", "🏡", "🔧", "🔥", "❄️", "💧", "🚿", "🛏️", "🧺", "🍳", "💡", "🔌",
    "🚗", "🏍️", "🚲", "⛽",
    "🩺", "🦷", "👓", "💊", "💉", "🏥",
    "🐾", "🐶", "🐱",
    "📄", "🆔", "🛂", "💳", "🧾", "💰",
    "💻", "📱", "🔑",
    "🌱", "🌿", "🌳",
    "💇", "🏃", "👟", "⚽", "🏋️",
    "🎸", "✈️", "👶", "🎁", "⭐", "📦",
)

@Composable
fun EmojiSuggestions(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.emoji_suggestions)
    val current = selected.trim()
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(SUGGESTED_EMOJIS, key = { it }) { emoji ->
            val isSelected = emoji == current
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .selectable(selected = isSelected, onClick = { onSelect(emoji) }, role = Role.RadioButton),
                contentAlignment = Alignment.Center,
            ) {
                Text(emoji, fontSize = 24.sp)
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun EmojiSuggestionsPreview() {
    BitacoraTheme(dynamicColor = false) {
        EmojiSuggestions(selected = "🚗", onSelect = {})
    }
}
