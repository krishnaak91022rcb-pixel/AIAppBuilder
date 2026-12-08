package com.aiappbuilder.mobile.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.aiappbuilder.mobile.ui.theme.BlueLight
import com.aiappbuilder.mobile.ui.theme.Spacing
import com.aiappbuilder.mobile.ui.theme.TextPrimary
import com.aiappbuilder.mobile.ui.theme.TextSecondary

/** Compact metric card. Only shows values that are factually true right now. */
@Composable
fun StatTile(
    label: String,
    value: String,
    caption: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = BlueLight
) {
    GlassCard(modifier = modifier.fillMaxSize()) {
        IconBadge(icon = icon, tint = tint)
        Spacer(Modifier.height(Spacing.sm))
        Text(label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        Text(value, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
        Spacer(Modifier.height(Spacing.xs))
        Text(caption, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
    }
}
