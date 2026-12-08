package com.aiappbuilder.mobile.ui.screens.projects

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aiappbuilder.mobile.domain.model.AppProject
import com.aiappbuilder.mobile.ui.components.EmptyState
import com.aiappbuilder.mobile.ui.components.PrimaryButton
import com.aiappbuilder.mobile.ui.components.ScreenHeader
import com.aiappbuilder.mobile.ui.components.ScreenList
import com.aiappbuilder.mobile.ui.components.SecondaryButton
import com.aiappbuilder.mobile.ui.theme.BlueAccent
import com.aiappbuilder.mobile.ui.theme.ErrorRed
import com.aiappbuilder.mobile.ui.theme.NavyElevated
import com.aiappbuilder.mobile.ui.theme.Spacing
import com.aiappbuilder.mobile.ui.theme.TextPrimary
import com.aiappbuilder.mobile.ui.theme.TextSecondary

@Composable
fun ProjectsScreen(
    onCreateApp: () -> Unit,
    onUploadZip: () -> Unit,
    onOpenProject: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: ProjectsViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingDelete by remember { mutableStateOf<AppProject?>(null) }

    ScreenList(modifier = modifier) {
        item {
            ScreenHeader(title = "Projects", subtitle = "Apps you create or import")
        }
        when (val current = state) {
            ProjectsUiState.Loading -> item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.xl),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = BlueAccent)
                }
            }
            ProjectsUiState.Empty -> item {
                EmptyState(
                    icon = Icons.Rounded.FolderOpen,
                    title = "No projects yet",
                    message = "Generate an app with AI or import a project ZIP to see it here."
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        PrimaryButton(
                            text = "Create New App",
                            icon = Icons.Rounded.AutoAwesome,
                            onClick = onCreateApp
                        )
                        SecondaryButton(
                            text = "Upload Project ZIP",
                            icon = Icons.Rounded.FolderZip,
                            onClick = onUploadZip
                        )
                    }
                }
            }
            is ProjectsUiState.Content -> {
                item {
                    PrimaryButton(
                        text = "Create New App",
                        icon = Icons.Rounded.AutoAwesome,
                        onClick = onCreateApp
                    )
                }
                item {
                    SecondaryButton(
                        text = "Upload Project ZIP",
                        icon = Icons.Rounded.FolderZip,
                        onClick = onUploadZip
                    )
                }
                items(
                    items = current.projects,
                    key = { it.id }
                ) { project ->
                    ProjectCard(
                        project = project,
                        onClick = { onOpenProject(project.id) },
                        onDelete = { pendingDelete = project }
                    )
                }
            }
        }
    }

    val toDelete = pendingDelete
    if (toDelete != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete project?") },
            text = {
                Text("\"${toDelete.name}\" and its files will be permanently removed from this device.")
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteProject(toDelete.id)
                    pendingDelete = null
                }) {
                    Text("Delete", color = ErrorRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            },
            containerColor = NavyElevated,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary
        )
    }
}
