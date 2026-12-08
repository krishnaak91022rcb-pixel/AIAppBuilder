package com.aiappbuilder.mobile.ui.screens.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aiappbuilder.mobile.domain.model.GenerationRecord
import com.aiappbuilder.mobile.domain.model.GenerationStatus
import com.aiappbuilder.mobile.ui.components.AppTopBar
import com.aiappbuilder.mobile.ui.components.ChipTone
import com.aiappbuilder.mobile.ui.components.EmptyState
import com.aiappbuilder.mobile.ui.components.GlassCard
import com.aiappbuilder.mobile.ui.components.GlassDivider
import com.aiappbuilder.mobile.ui.components.IconBadge
import com.aiappbuilder.mobile.ui.components.InfoRow
import com.aiappbuilder.mobile.ui.components.ScreenList
import com.aiappbuilder.mobile.ui.components.SecondaryButton
import com.aiappbuilder.mobile.ui.components.StatusChip
import com.aiappbuilder.mobile.ui.theme.BlueAccent
import com.aiappbuilder.mobile.ui.theme.ErrorRed
import com.aiappbuilder.mobile.ui.theme.NavyElevated
import com.aiappbuilder.mobile.ui.theme.Spacing
import com.aiappbuilder.mobile.ui.theme.TextPrimary
import com.aiappbuilder.mobile.ui.theme.TextSecondary
import java.text.DateFormat
import java.util.Date

/** Previous generation attempts (successful, failed and cancelled). Prompts are stored locally; API keys never are. */
@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenProject: (String) -> Unit = {},
    viewModel: HistoryViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var expandedId by remember { mutableStateOf<String?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        AppTopBar(title = "Generation history", onBack = onBack)
        ScreenList {
            when (val current = state) {
                HistoryUiState.Loading -> item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        CircularProgressIndicator(color = BlueAccent)
                    }
                }
                is HistoryUiState.Loaded -> {
                    if (current.items.isEmpty()) {
                        item {
                            EmptyState(
                                icon = Icons.Rounded.History,
                                title = "No generations yet",
                                message = "Every app you generate (or try to generate) is listed here."
                            )
                        }
                    } else {
                        items(current.items, key = { it.record.id }) { item ->
                            HistoryCard(
                                item = item,
                                expanded = expandedId == item.record.id,
                                onToggle = { expandedId = if (expandedId == item.record.id) null else item.record.id },
                                onOpenProject = onOpenProject
                            )
                        }
                        item {
                            SecondaryButton(
                                text = "Clear history",
                                icon = Icons.Rounded.DeleteOutline,
                                onClick = { confirmClear = true }
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear history?") },
            text = { Text("All generation records are removed. Generated projects stay in Projects.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clear()
                    confirmClear = false
                }) { Text("Clear", color = ErrorRed) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel", color = TextSecondary) }
            },
            containerColor = NavyElevated,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary
        )
    }
}

@Composable
private fun HistoryCard(
    item: HistoryItem,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenProject: (String) -> Unit
) {
    val record: GenerationRecord = item.record
    GlassCard(modifier = Modifier.fillMaxWidth(), onClick = onToggle) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = Icons.Rounded.AutoAwesome)
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    record.appName.ifBlank { "Untitled" },
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(record.createdAtMillis)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
            Spacer(Modifier.width(Spacing.sm))
            when (record.status) {
                GenerationStatus.SUCCESS -> StatusChip("Success", tone = ChipTone.Success)
                GenerationStatus.FAILED -> StatusChip("Failed", tone = ChipTone.Error)
                GenerationStatus.CANCELLED -> StatusChip("Cancelled", tone = ChipTone.Reserved)
            }
        }
        GlassDivider()
        InfoRow("Settings", "${record.language.label} · ${record.uiFramework.label} · min SDK ${record.minSdk}")
        if (record.model != null) InfoRow("Model", record.model)
        InfoRow("Prompt", if (expanded) record.prompt else record.prompt.take(140) + if (record.prompt.length > 140) "…" else "")
        if (record.errorMessage != null && record.status == GenerationStatus.FAILED) {
            InfoRow("Error", record.errorMessage)
        }
        if (record.projectId != null) {
            Spacer(Modifier.height(Spacing.sm))
            if (item.projectExists) {
                SecondaryButton(
                    text = "Open project",
                    icon = Icons.Rounded.FolderOpen,
                    onClick = { onOpenProject(record.projectId) }
                )
            } else {
                Text("The generated project was deleted.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
        }
    }
}
