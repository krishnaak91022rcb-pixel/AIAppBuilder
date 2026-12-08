package com.aiappbuilder.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.aiappbuilder.mobile.domain.model.FeatureStatus
import com.aiappbuilder.mobile.ui.theme.BlueLight
import com.aiappbuilder.mobile.ui.theme.ErrorRed
import com.aiappbuilder.mobile.ui.theme.SuccessGreen
import com.aiappbuilder.mobile.ui.theme.WarningAmber

enum class ChipTone { Success, Reserved, Info, Error }

@Composable
fun StatusChip(
    text: String,
    modifier: Modifier = Modifier,
    tone: ChipTone = ChipTone.Info
) {
    val color = when (tone) {
        ChipTone.Success -> SuccessGreen
        ChipTone.Reserved -> WarningAmber
        ChipTone.Info -> BlueLight
        ChipTone.Error -> ErrorRed
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.35f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Composable
fun FeatureStatusChip(status: FeatureStatus, modifier: Modifier = Modifier) {
    when (status) {
        FeatureStatus.AVAILABLE -> StatusChip("Ready", modifier, ChipTone.Success)
        FeatureStatus.RESERVED -> StatusChip("Reserved", modifier, ChipTone.Reserved)
    }
}
