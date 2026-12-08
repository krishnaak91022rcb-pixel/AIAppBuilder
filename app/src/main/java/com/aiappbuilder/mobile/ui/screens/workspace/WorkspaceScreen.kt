package com.aiappbuilder.mobile.ui.screens.workspace

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aiappbuilder.mobile.data.workspace.FileEntry
import com.aiappbuilder.mobile.domain.model.AppProject
import com.aiappbuilder.mobile.domain.model.ProjectSource
import com.aiappbuilder.mobile.ui.components.AppTopBar
import com.aiappbuilder.mobile.ui.components.EmptyState
import com.aiappbuilder.mobile.ui.components.GlassCard
import com.aiappbuilder.mobile.ui.components.GlassDivider
import com.aiappbuilder.mobile.ui.components.GlassTextField
import com.aiappbuilder.mobile.ui.components.IconBadge
import com.aiappbuilder.mobile.ui.components.InfoRow
import com.aiappbuilder.mobile.ui.components.ProjectDetailRows
import com.aiappbuilder.mobile.ui.components.ReservedBanner
import com.aiappbuilder.mobile.ui.components.ScreenList
import com.aiappbuilder.mobile.ui.components.SecondaryButton
import com.aiappbuilder.mobile.ui.components.SectionTitle
import com.aiappbuilder.mobile.ui.components.StatusChip
import com.aiappbuilder.mobile.ui.theme.BlueAccent
import com.aiappbuilder.mobile.ui.theme.CyanAccent
import com.aiappbuilder.mobile.ui.theme.Spacing
import com.aiappbuilder.mobile.ui.theme.TextMuted
import com.aiappbuilder.mobile.ui.theme.TextPrimary
import com.aiappbuilder.mobile.ui.theme.TextSecondary
import com.aiappbuilder.mobile.util.formatBytes
import java.text.DateFormat
import java.util.Date

/** Read-only project workspace: project facts and a safe file browser. */
@Composable
fun WorkspaceScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WorkspaceViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val project = state.project

    BackHandler(enabled = state.editor != null || state.openFile != null || state.currentPath.isNotEmpty()) {
        viewModel.navigateBack()
    }

    Column(modifier = modifier) {
        AppTopBar(title = project?.name ?: "Project", onBack = onBack)
        val openFile = state.openFile
        var showNew by remember { mutableStateOf(false) }
        var newName by remember { mutableStateOf("") }
        var newIsFolder by remember { mutableStateOf(false) }
        val editor = state.editor
        if (editor != null) {
            EditorPane(editor, viewModel, Modifier.weight(1f))
            return@Column
        }
        if (showNew) {
            AlertDialog(
                onDismissRequest = { showNew = false },
                title = { Text(if (newIsFolder) "New folder" else "New file") },
                text = { GlassTextField(newName, { newName = it }, Modifier.fillMaxWidth(), label = "Name (e.g. Utils.kt)") },
                confirmButton = { TextButton({ showNew = false; viewModel.createFile(newName, newIsFolder); newName = "" }) { Text("Create") } },
                dismissButton = { TextButton({ showNew = false }) { Text("Cancel") } }
            )
        }
        ScreenList {
            when {
                state.loading -> item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        CircularProgressIndicator(color = BlueAccent)
                    }
                }
                project == null -> item {
                    EmptyState(
                        icon = Icons.Rounded.FolderZip,
                        title = "Project not found",
                        message = "This project no longer exists. It may have been deleted."
                    )
                }
                openFile != null -> {
                    item { FileHeader(openFile, onClose = viewModel::closeFile) }
                    when {
                        openFile.error != null -> item { NoteText(openFile.error) }
                        openFile.binary -> item { NoteText("Binary file (${formatBytes(openFile.sizeBytes)}). It can not be shown as text.") }
                        else -> {
                            if (openFile.truncated) {
                                item { NoteText("Only the first part of this ${formatBytes(openFile.sizeBytes)} file is shown.") }
                            }
                            items(openFile.lines) { line ->
                                Text(
                                    text = line.ifEmpty { " " },
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp
                                    ),
                                    color = TextPrimary,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
                else -> {
                    item { ProjectSummaryCard(project) }
                    item {
                        ReservedBanner(
                            "Tap a text file to edit it. Changes are saved to the project and every save keeps a restorable version. Building from the app is not available yet."
                        )
                    }
                    item { SectionTitle("Files") }
                    item {
                        PathBar(
                            path = state.currentPath,
                            onUp = { viewModel.navigateBack() }
                        )
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SecondaryButton(text = "New file", icon = Icons.Rounded.Add, onClick = { newIsFolder = false; showNew = true })
                            SecondaryButton(text = "New folder", icon = Icons.Rounded.Folder, onClick = { newIsFolder = true; showNew = true })
                        }
                    }
                    if (state.browserError != null) item { NoteText(state.browserError.orEmpty()) }
                    if (state.entries.isEmpty() && state.browserError == null) item { NoteText("This folder is empty.") }
                    items(state.entries, key = { it.relativePath }) { entry ->
                        FileRow(
                            entry = entry,
                            onClick = {
                                if (entry.isDirectory) viewModel.openDirectory(entry.relativePath)
                                else viewModel.openFile(entry.relativePath)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProjectSummaryCard(project: AppProject) {
    val isAi = project.source == ProjectSource.AI_GENERATED
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = if (isAi) Icons.Rounded.AutoAwesome else Icons.Rounded.FolderZip, tint = CyanAccent)
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    project.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(Spacing.sm))
            StatusChip(if (isAi) "AI generated" else "Imported ZIP")
        }
        GlassDivider()
        val date = if (project.createdAtMillis > 0L) {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(project.createdAtMillis))
        } else {
            "Unknown"
        }
        InfoRow(if (isAi) "Generated" else "Imported", date)
        project.details?.let { ProjectDetailRows(it) }
    }
}

@Composable
private fun PathBar(path: String, onUp: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (path.isNotEmpty()) {
                Icon(
                    Icons.Rounded.ArrowUpward,
                    contentDescription = "Up one folder",
                    tint = BlueAccent,
                    modifier = Modifier
                        .size(28.dp)
                        .clickable(onClick = onUp)
                )
                Spacer(Modifier.width(Spacing.sm))
            }
            Text(
                text = "/" + path,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun FileRow(entry: FileEntry, onClick: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                contentDescription = null,
                tint = if (entry.isDirectory) CyanAccent else TextSecondary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(Spacing.md))
            Text(
                entry.name,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!entry.isDirectory) {
                Spacer(Modifier.width(Spacing.sm))
                Text(formatBytes(entry.sizeBytes), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
            }
        }
    }
}

@Composable
private fun FileHeader(file: OpenFile, onClose: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            file.path,
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            color = TextPrimary
        )
        Spacer(Modifier.height(8.dp))
        SecondaryButton(text = "Close file", icon = Icons.Rounded.Close, onClick = onClose)
    }
}

@Composable
private fun NoteText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
}
