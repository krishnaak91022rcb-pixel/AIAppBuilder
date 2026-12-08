package com.aiappbuilder.mobile.ui.screens.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aiappbuilder.mobile.ui.components.AdaptiveGrid
import com.aiappbuilder.mobile.ui.components.FeatureRow
import com.aiappbuilder.mobile.ui.components.GlassCard
import com.aiappbuilder.mobile.ui.components.GlassDivider
import com.aiappbuilder.mobile.ui.components.IconBadge
import com.aiappbuilder.mobile.ui.components.PrimaryButton
import com.aiappbuilder.mobile.ui.components.ScreenHeader
import com.aiappbuilder.mobile.ui.components.ScreenList
import com.aiappbuilder.mobile.ui.components.SecondaryButton
import com.aiappbuilder.mobile.ui.components.SectionTitle
import com.aiappbuilder.mobile.ui.theme.BlueLight
import com.aiappbuilder.mobile.ui.theme.CyanAccent
import com.aiappbuilder.mobile.ui.theme.Spacing
import com.aiappbuilder.mobile.ui.theme.TextPrimary
import com.aiappbuilder.mobile.ui.theme.TextSecondary
import com.aiappbuilder.mobile.ui.theme.VioletAccent

private data class QuickAction(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tint: Color,
    val onClick: () -> Unit
)

@Composable
fun HomeScreen(
    onCreateApp: () -> Unit,
    onUploadZip: () -> Unit,
    onOpenProjects: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val quickActions = listOf(
        QuickAction("Create New App", "From an AI prompt", Icons.Rounded.AutoAwesome, BlueLight, onCreateApp),
        QuickAction("Upload ZIP", "Existing project", Icons.Rounded.FolderZip, CyanAccent, onUploadZip),
        QuickAction("Projects", "Your workspace", Icons.Rounded.Folder, VioletAccent, onOpenProjects)
    )

    ScreenList(modifier = modifier) {
        item {
            ScreenHeader(title = state.appName, subtitle = state.tagline)
        }
        item {
            GlassCard {
                Text(
                    "Welcome",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    "Start by creating a new app or importing an existing Android Studio project.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(Spacing.md))
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    PrimaryButton(
                        text = "Create New App",
                        icon = Icons.Rounded.AutoAwesome,
                        onClick = onCreateApp
                    )
                    SecondaryButton(
                        text = "Upload Project ZIP",
                        icon = Icons.Rounded.FolderZip,
                        onClick = onUploadZip
                    )
                }
            }
        }
        item { SectionTitle("Quick actions") }
        item {
            AdaptiveGrid(items = quickActions, minItemWidth = 150.dp) { action ->
                GlassCard(onClick = action.onClick, modifier = Modifier.fillMaxSize()) {
                    IconBadge(icon = action.icon, tint = action.tint)
                    Spacer(Modifier.height(Spacing.sm))
                    Text(action.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(action.subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
            }
        }
        item { SectionTitle("Capabilities") }
        item {
            GlassCard {
                state.features.forEachIndexed { index, info ->
                    if (index > 0) GlassDivider()
                    FeatureRow(info = info)
                }
            }
        }
    }
}
