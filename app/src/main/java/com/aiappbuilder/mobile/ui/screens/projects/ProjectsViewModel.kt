package com.aiappbuilder.mobile.ui.screens.projects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiappbuilder.mobile.di.AppContainer
import com.aiappbuilder.mobile.domain.model.AppProject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ProjectsUiState {
    data object Loading : ProjectsUiState
    data object Empty : ProjectsUiState
    data class Content(val projects: List<AppProject>) : ProjectsUiState
}

class ProjectsViewModel : ViewModel() {
    private val repository = AppContainer.projectRepository

    val uiState: StateFlow<ProjectsUiState> = repository.observeProjects()
        .map { projects ->
            if (projects.isEmpty()) ProjectsUiState.Empty else ProjectsUiState.Content(projects)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ProjectsUiState.Loading
        )

    /** Permanently deletes an imported project and its files. */
    fun deleteProject(id: String) {
        viewModelScope.launch { repository.deleteProject(id) }
    }
}
