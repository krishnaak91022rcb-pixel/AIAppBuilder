package com.aiappbuilder.mobile.domain.model

/**
 * Honest list of what exists in this build.
 * Foundation (Part 1), ZIP import (Part 2) and AI app generation (Part 3) are AVAILABLE; the rest is RESERVED.
 */
object FeatureCatalog {
    val all: List<FeatureInfo> = listOf(
        FeatureInfo(
            AppFeature.FOUNDATION,
            "App foundation",
            "Navigation, premium theme and reusable UI components",
            FeatureStatus.AVAILABLE
        ),
        FeatureInfo(
            AppFeature.CREATE_WITH_AI,
            "Create apps with AI",
            "Describe an app and generate an Android project with Gemini",
            FeatureStatus.AVAILABLE
        ),
        FeatureInfo(
            AppFeature.UPLOAD_ZIP,
            "Import project ZIP",
            "Pick, validate and import an Android Studio project ZIP",
            FeatureStatus.AVAILABLE
        ),
        FeatureInfo(
            AppFeature.AI_CODE_ANALYSIS,
            "Gemini code analysis",
            "Analyze and modify source code with Gemini",
            FeatureStatus.RESERVED
        ),
        FeatureInfo(
            AppFeature.CLOUD_BUILD,
            "Cloud APK builds",
            "Build APK files with GitHub Actions",
            FeatureStatus.RESERVED
        ),
        FeatureInfo(
            AppFeature.AUTO_FIX,
            "Build error auto-fix",
            "Analyze failed builds and propose fixes",
            FeatureStatus.RESERVED
        )
    )
}
