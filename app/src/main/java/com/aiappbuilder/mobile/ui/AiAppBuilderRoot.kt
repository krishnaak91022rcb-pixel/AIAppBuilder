package com.aiappbuilder.mobile.ui

import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.aiappbuilder.mobile.ui.components.AppBackground
import com.aiappbuilder.mobile.ui.navigation.AppBottomBar
import com.aiappbuilder.mobile.ui.navigation.AppNavHost
import com.aiappbuilder.mobile.ui.navigation.navigateTopLevel
import com.aiappbuilder.mobile.ui.navigation.topLevelRoutes

/** Root composable: background + scaffold + bottom bar (top-level screens only) + nav host. */
@Composable
fun AiAppBuilderRoot() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    AppBackground {
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                if (currentRoute in topLevelRoutes) {
                    AppBottomBar(
                        currentRoute = currentRoute,
                        onNavigate = { navController.navigateTopLevel(it) }
                    )
                }
            }
        ) { innerPadding ->
            AppNavHost(
                navController = navController,
                innerPadding = innerPadding
            )
        }
    }
}
