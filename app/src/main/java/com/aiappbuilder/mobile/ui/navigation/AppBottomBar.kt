package com.aiappbuilder.mobile.ui.navigation

import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aiappbuilder.mobile.ui.theme.BlueLight
import com.aiappbuilder.mobile.ui.theme.NavyElevated
import com.aiappbuilder.mobile.ui.theme.NavySurface
import com.aiappbuilder.mobile.ui.theme.TextMuted
import com.aiappbuilder.mobile.ui.theme.TextPrimary

@Composable
fun AppBottomBar(
    currentRoute: String?,
    onNavigate: (Screen) -> Unit,
    modifier: Modifier = Modifier
) {
    NavigationBar(
        modifier = modifier,
        containerColor = NavySurface.copy(alpha = 0.94f),
        tonalElevation = 0.dp
    ) {
        bottomNavItems.forEach { item ->
            NavigationBarItem(
                selected = currentRoute == item.screen.route,
                onClick = { onNavigate(item.screen) },
                icon = { Icon(item.icon, contentDescription = item.label) },
                label = { Text(item.label) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = BlueLight,
                    selectedTextColor = TextPrimary,
                    indicatorColor = NavyElevated,
                    unselectedIconColor = TextMuted,
                    unselectedTextColor = TextMuted
                )
            )
        }
    }
}
