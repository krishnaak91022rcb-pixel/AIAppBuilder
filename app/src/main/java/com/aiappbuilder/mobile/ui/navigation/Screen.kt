package com.aiappbuilder.mobile.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.ui.graphics.vector.ImageVector

sealed class Screen(val route: String) {
    data object Home : Screen("home")
    data object Dashboard : Screen("dashboard")
    data object Projects : Screen("projects")
    data object Settings : Screen("settings")
    data object CreateApp : Screen("create_app")
    data object UploadZip : Screen("upload_zip")
    data object History : Screen("history")
    data object Workspace : Screen("workspace/{projectId}") {
        const val ARG_PROJECT_ID = "projectId"
        fun createRoute(projectId: String) = "workspace/$projectId"
    }
}

data class BottomNavItem(
    val screen: Screen,
    val label: String,
    val icon: ImageVector
)

val bottomNavItems: List<BottomNavItem> = listOf(
    BottomNavItem(Screen.Home, "Home", Icons.Rounded.Home),
    BottomNavItem(Screen.Dashboard, "Dashboard", Icons.Rounded.Dashboard),
    BottomNavItem(Screen.Projects, "Projects", Icons.Rounded.Folder),
    BottomNavItem(Screen.Settings, "Settings", Icons.Rounded.Settings)
)

val topLevelRoutes: Set<String> = bottomNavItems.map { it.screen.route }.toSet()
