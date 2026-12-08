package com.aiappbuilder.mobile.ui.screens.dashboard

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.Folder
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
import com.aiappbuilder.mobile.ui.components.ReservedBanner
import com.aiappbuilder.mobile.ui.components.ScreenHeader
import com.aiappbuilder.mobile.ui.components.ScreenList
import com.aiappbuilder.mobile.ui.components.SectionTitle
import com.aiappbuilder.mobile.ui.components.StatTile
import com.aiappbuilder.mobile.ui.theme.BlueLight
import com.aiappbuilder.mobile.ui.theme.CyanAccent
import com.aiappbuilder.mobile.ui.theme.VioletAccent
import com.aiappbuilder.mobile.ui.theme.WarningAmber

private data class Stat(
    val label: String,
    val value: String,
    val caption: String,
    val icon: ImageVector,
    val tint: Color
)

@Composable
fun DashboardScreen(
    modifier: Modifier = Modifier,
    viewModel: DashboardViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    // Only facts that are true now: the project count is real; builds, AI and GitHub are not implemented yet.
    val stats = listOf(
        Stat(
            "Projects",
            state.projectCount.toString(),
            if (state.projectCount == 0) "No projects yet" else "In your workspace",
            Icons.Rounded.Folder,
            BlueLight
        ),
        Stat("Builds", "—", "Build pipeline reserved", Icons.Rounded.Construction, WarningAmber),
        Stat(
            "AI engine",
            if (state.aiConfigured) "Gemini ready" else "Not set up",
            if (state.aiConfigured) "API key configured" else "Add an API key in Settings",
            Icons.Rounded.AutoAwesome,
            VioletAccent
        ),
        Stat("GitHub", "Not connected", "Cloud builds reserved", Icons.Rounded.Cloud, CyanAccent)
    )

    ScreenList(modifier = modifier) {
        item {
            ScreenHeader(title = "Dashboard", subtitle = "Overview of your workspace")
        }
        item {
            AdaptiveGrid(items = stats, minItemWidth = 150.dp) { stat ->
                StatTile(
                    label = stat.label,
                    value = stat.value,
                    caption = stat.caption,
                    icon = stat.icon,
                    tint = stat.tint
                )
            }
        }
        item { SectionTitle("Build progress") }
        item {
            GlassCard {
                state.features.forEachIndexed { index, info ->
                    if (index > 0) GlassDivider()
                    FeatureRow(info = info)
                }
            }
        }
        item {
            ReservedBanner("Project count and AI status are live. Build statistics will appear here once builds are added in a later part.")
        }
    }
}
