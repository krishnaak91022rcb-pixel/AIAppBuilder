package com.aiappbuilder.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.aiappbuilder.mobile.ui.theme.BlueAccent
import com.aiappbuilder.mobile.ui.theme.NavyDeep
import com.aiappbuilder.mobile.ui.theme.NavyMid
import com.aiappbuilder.mobile.ui.theme.VioletAccent

/** Navy gradient with two soft colored glows, used behind every screen. */
@Composable
fun AppBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(NavyDeep, NavyMid, NavyDeep)))
            .drawBehind {
                val radius = size.minDimension * 0.8f
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(BlueAccent.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.9f, size.height * 0.05f),
                        radius = radius
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(VioletAccent.copy(alpha = 0.16f), Color.Transparent),
                        center = Offset(size.width * 0.05f, size.height * 0.85f),
                        radius = radius
                    )
                )
            },
        content = content
    )
}
