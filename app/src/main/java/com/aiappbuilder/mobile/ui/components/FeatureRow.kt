package com.aiappbuilder.mobile.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.aiappbuilder.mobile.domain.model.AppFeature
import com.aiappbuilder.mobile.domain.model.FeatureInfo
import com.aiappbuilder.mobile.ui.theme.Spacing
import com.aiappbuilder.mobile.ui.theme.TextPrimary
import com.aiappbuilder.mobile.ui.theme.TextSecondary

fun AppFeature.icon(): ImageVector = when (this) {
    AppFeature.FOUNDATION -> Icons.Rounded.Dashboard
    AppFeature.CREATE_WITH_AI -> Icons.Rounded.AutoAwesome
    AppFeature.UPLOAD_ZIP -> Icons.Rounded.FolderZip
    AppFeature.AI_CODE_ANALYSIS -> Icons.Rounded.Psychology
    AppFeature.CLOUD_BUILD -> Icons.Rounded.Cloud
    AppFeature.AUTO_FIX -> Icons.Rounded.BugReport
}

@Composable
fun FeatureRow(info: FeatureInfo, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBadge(icon = info.feature.icon())
        Spacer(Modifier.width(Spacing.md))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(info.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(info.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
        Spacer(Modifier.width(Spacing.sm))
        FeatureStatusChip(info.status)
    }
}
