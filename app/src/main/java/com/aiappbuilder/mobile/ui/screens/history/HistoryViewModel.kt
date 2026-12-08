package com.aiappbuilder.mobile.ui.screens.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiappbuilder.mobile.di.AppContainer
import com.aiappbuilder.mobile.domain.model.GenerationRecord
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HistoryItem(val record: GenerationRecord, val projectExists: Boolean)

sealed interface HistoryUiState {
    data object Loading : HistoryUiState
    data class Loaded(val items: List<HistoryItem>) : HistoryUiState
}

class HistoryViewModel : ViewModel() {
    private val history = AppContainer.historyRepository

    val uiState: StateFlow<HistoryUiState> = combine(
        history.observe(),
        AppContainer.projectRepository.observeProjects()
    ) { records, projects ->
        val ids = projects.map { it.id }.toSet()
        HistoryUiState.Loaded(records.map { HistoryItem(it, it.projectId != null && it.projectId in ids) })
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HistoryUiState.Loading
    )

    fun clear() {
        viewModelScope.launch { history.clear() }
    }
}
