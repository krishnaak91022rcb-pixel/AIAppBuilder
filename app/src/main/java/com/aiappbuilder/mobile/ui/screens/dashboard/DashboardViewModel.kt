package com.aiappbuilder.mobile.ui.screens.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiappbuilder.mobile.di.AppContainer
import com.aiappbuilder.mobile.domain.model.FeatureCatalog
import com.aiappbuilder.mobile.domain.model.FeatureInfo
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class DashboardUiState(
    val projectCount: Int = 0,
    val features: List<FeatureInfo> = FeatureCatalog.all,
    val aiConfigured: Boolean = false
)

class DashboardViewModel : ViewModel() {
    private val repository = AppContainer.projectRepository

    val uiState: StateFlow<DashboardUiState> = combine(
        repository.observeProjects(),
        AppContainer.geminiRepository.keyStatus
    ) { projects, key -> DashboardUiState(projectCount = projects.size, aiConfigured = key.configured) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DashboardUiState()
        )
}
