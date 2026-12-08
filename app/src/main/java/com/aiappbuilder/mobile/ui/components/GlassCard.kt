package com.aiappbuilder.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.aiappbuilder.mobile.ui.theme.Dimens
import com.aiappbuilder.mobile.ui.theme.GlassBorder
import com.aiappbuilder.mobile.ui.theme.GlassFill
import com.aiappbuilder.mobile.ui.theme.GlassHighlight
import com.aiappbuilder.mobile.ui.theme.Spacing

/** Translucent "glass" surface with a soft highlight and hairline border. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(Spacing.md),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(Dimens.cardRadius)
    val base = modifier
        .clip(shape)
        .background(Brush.verticalGradient(listOf(GlassHighlight, GlassFill)))
        .border(1.dp, GlassBorder, shape)
    val interactive = if (onClick != null) base.clickable(onClick = onClick) else base
    Column(
        modifier = interactive.padding(contentPadding),
        content = content
    )
}

@Composable
fun GlassDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(vertical = Spacing.sm),
        thickness = 1.dp,
        color = GlassBorder
    )
}
