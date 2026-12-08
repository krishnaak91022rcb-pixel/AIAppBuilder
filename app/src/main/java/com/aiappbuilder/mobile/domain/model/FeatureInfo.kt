package com.aiappbuilder.mobile.domain.model

enum class FeatureStatus { AVAILABLE, RESERVED }

enum class AppFeature {
    FOUNDATION,
    CREATE_WITH_AI,
    UPLOAD_ZIP,
    AI_CODE_ANALYSIS,
    CLOUD_BUILD,
    AUTO_FIX
}

data class FeatureInfo(
    val feature: AppFeature,
    val title: String,
    val description: String,
    val status: FeatureStatus
)
