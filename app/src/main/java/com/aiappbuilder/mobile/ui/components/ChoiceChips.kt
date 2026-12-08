package com.aiappbuilder.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import com.aiappbuilder.mobile.ui.theme.BlueAccent
import com.aiappbuilder.mobile.ui.theme.GlassBorder
import com.aiappbuilder.mobile.ui.theme.GlassFill
import com.aiappbuilder.mobile.ui.theme.TextMuted
import com.aiappbuilder.mobile.ui.theme.TextPrimary
import com.aiappbuilder.mobile.ui.theme.TextSecondary

/** Single-choice selector shown as a horizontally scrollable row of glass chips. */
@Composable
fun <T> ChoiceChips(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: (T) -> Boolean = { true }
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            val enabled = isEnabled(option)
            Text(
                text = label(option),
                style = MaterialTheme.typography.labelLarge,
                color = when {
                    !enabled -> TextMuted
                    isSelected -> TextPrimary
                    else -> TextSecondary
                },
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (isSelected) BlueAccent.copy(alpha = 0.25f) else GlassFill)
                    .border(1.dp, if (isSelected) BlueAccent else GlassBorder, CircleShape)
                    .clickable(enabled = enabled, role = Role.RadioButton) { onSelect(option) }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
    }
}
