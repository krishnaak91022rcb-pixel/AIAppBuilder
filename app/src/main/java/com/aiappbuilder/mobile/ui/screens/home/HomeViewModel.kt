package com.aiappbuilder.mobile.ui.screens.home

import androidx.lifecycle.ViewModel
import com.aiappbuilder.mobile.domain.model.FeatureCatalog
import com.aiappbuilder.mobile.domain.model.FeatureInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class HomeUiState(
    val appName: String = "AI App Builder",
    val tagline: String = "Build, modify and ship Android apps with AI",
    val features: List<FeatureInfo> = FeatureCatalog.all
)

class HomeViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()
}
