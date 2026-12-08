package com.aiappbuilder.mobile.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.aiappbuilder.mobile.ui.screens.createapp.CreateAppScreen
import com.aiappbuilder.mobile.ui.screens.dashboard.DashboardScreen
import com.aiappbuilder.mobile.ui.screens.history.HistoryScreen
import com.aiappbuilder.mobile.ui.screens.home.HomeScreen
import com.aiappbuilder.mobile.ui.screens.projects.ProjectsScreen
import com.aiappbuilder.mobile.ui.screens.settings.SettingsScreen
import com.aiappbuilder.mobile.ui.screens.upload.UploadZipScreen
import com.aiappbuilder.mobile.ui.screens.workspace.WorkspaceScreen

private const val FADE_MS = 220
private const val SLIDE_MS = 300

@Composable
fun AppNavHost(
    navController: NavHostController,
    innerPadding: PaddingValues,
    modifier: Modifier = Modifier
) {
    val screenModifier = modifier.padding(innerPadding)

    NavHost(
        navController = navController,
        startDestination = Screen.Home.route,
        enterTransition = { fadeIn(tween(FADE_MS)) },
        exitTransition = { fadeOut(tween(FADE_MS)) },
        popEnterTransition = { fadeIn(tween(FADE_MS)) },
        popExitTransition = { fadeOut(tween(FADE_MS)) }
    ) {
        composable(Screen.Home.route) {
            HomeScreen(
                modifier = screenModifier,
                onCreateApp = { navController.navigate(Screen.CreateApp.route) },
                onUploadZip = { navController.navigate(Screen.UploadZip.route) },
                onOpenProjects = { navController.navigateTopLevel(Screen.Projects) }
            )
        }
        composable(Screen.Dashboard.route) {
            DashboardScreen(modifier = screenModifier)
        }
        composable(Screen.Projects.route) {
            ProjectsScreen(
                modifier = screenModifier,
                onCreateApp = { navController.navigate(Screen.CreateApp.route) },
                onUploadZip = { navController.navigate(Screen.UploadZip.route) },
                onOpenProject = { id -> navController.navigate(Screen.Workspace.createRoute(id)) }
            )
        }
        composable(Screen.Settings.route) {
            SettingsScreen(modifier = screenModifier)
        }
        composable(
            route = Screen.CreateApp.route,
            enterTransition = {
                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(SLIDE_MS))
            },
            popExitTransition = {
                slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(SLIDE_MS))
            }
        ) {
            CreateAppScreen(
                modifier = screenModifier,
                onBack = { navController.popBackStack() },
                onOpenSettings = { navController.navigateTopLevel(Screen.Settings) },
                onOpenProject = { id -> navController.navigate(Screen.Workspace.createRoute(id)) },
                onOpenHistory = { navController.navigate(Screen.History.route) }
            )
        }
        composable(
            route = Screen.UploadZip.route,
            enterTransition = {
                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(SLIDE_MS))
            },
            popExitTransition = {
                slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(SLIDE_MS))
            }
        ) {
            UploadZipScreen(
                modifier = screenModifier,
                onBack = { navController.popBackStack() },
                onOpenProjects = { navController.navigateTopLevel(Screen.Projects) }
            )
        }
        composable(
            route = Screen.History.route,
            enterTransition = {
                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(SLIDE_MS))
            },
            popExitTransition = {
                slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(SLIDE_MS))
            }
        ) {
            HistoryScreen(
                modifier = screenModifier,
                onBack = { navController.popBackStack() },
                onOpenProject = { id -> navController.navigate(Screen.Workspace.createRoute(id)) }
            )
        }
        composable(
            route = Screen.Workspace.route,
            arguments = listOf(navArgument(Screen.Workspace.ARG_PROJECT_ID) { type = NavType.StringType }),
            enterTransition = {
                slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(SLIDE_MS))
            },
            popExitTransition = {
                slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(SLIDE_MS))
            }
        ) {
            WorkspaceScreen(
                modifier = screenModifier,
                onBack = { navController.popBackStack() }
            )
        }
    }
}

/** Navigate to a bottom-bar destination without stacking duplicates. */
fun NavHostController.navigateTopLevel(screen: Screen) {
    navigate(screen.route) {
        popUpTo(graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
