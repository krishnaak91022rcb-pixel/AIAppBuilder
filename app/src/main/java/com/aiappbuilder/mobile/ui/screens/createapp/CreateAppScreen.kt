package com.aiappbuilder.mobile.ui.screens.createapp

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aiappbuilder.mobile.ui.components.AppTopBar
import com.aiappbuilder.mobile.ui.components.ScreenList

/**
 * AI app generator (Part 3). The prompt goes to Gemini, the answer is validated file by file and saved as a new
 * project in app-private storage. Leaving this screen while a generation runs cancels it.
 */
@Composable
fun CreateAppScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {},
    onOpenProject: (String) -> Unit = {},
    onOpenHistory: () -> Unit = {},
    viewModel: CreateAppViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Column(modifier = modifier) {
        AppTopBar(title = "Create New App", onBack = onBack)
        ScreenList {
            item { ModelStatusCard(state = state, onOpenSettings = onOpenSettings) }
            when (val phase = state.phase) {
                CreatePhase.Editing -> item { PromptFormCard(state = state, viewModel = viewModel) }
                is CreatePhase.Generating -> item { GeneratingCard(phase = phase, onCancel = viewModel::cancel) }
                is CreatePhase.Succeeded -> item {
                    ResultCard(
                        project = phase.project,
                        onOpen = { onOpenProject(phase.project.id) },
                        onNew = viewModel::startNew
                    )
                }
                is CreatePhase.Failed -> item {
                    GenerationErrorCard(
                        error = phase.error,
                        onRetry = viewModel::generate,
                        onEdit = viewModel::backToEditing,
                        onOpenSettings = onOpenSettings
                    )
                }
            }
            item { HistoryLinkButton(onClick = onOpenHistory) }
        }
    }
}
