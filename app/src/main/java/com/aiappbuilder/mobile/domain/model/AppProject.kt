package com.aiappbuilder.mobile.domain.model

enum class ProjectSource { AI_GENERATED, IMPORTED_ZIP }

enum class ModuleType(val label: String) {
    APPLICATION("app"),
    LIBRARY("library"),
    DYNAMIC_FEATURE("dynamic feature"),
    ANDROID_UNKNOWN("android"),
    OTHER("other")
}

data class ModuleInfo(
    /** Gradle path as written in settings, e.g. ":app" or ":feature:login". */
    val gradlePath: String,
    /** Folder relative to the project root, e.g. "app" or "feature/login". */
    val relativeDir: String,
    val type: ModuleType,
    /** build.gradle(.kts) relative to the project root, or null if the module has none. */
    val buildFile: String?
)

/** Everything detected about an imported Android Studio project. */
data class ImportedProjectDetails(
    val originalZipName: String,
    val zipSizeBytes: Long,
    val fileCount: Int,
    val totalBytes: Long,
    val settingsFile: String,
    val rootBuildFile: String?,
    val modules: List<ModuleInfo>,
    val appModule: String?,
    val namespace: String?,
    val applicationId: String?,
    val manifestPackage: String?,
    val minSdk: Int?,
    val targetSdk: Int?,
    val compileSdk: Int?,
    /** Source folders of the app module, relative to the project root. */
    val sourceFolders: List<String>,
    val kotlinFileCount: Int,
    val javaFileCount: Int,
    val usesCompose: Boolean,
    val hasGradleWrapper: Boolean,
    val hasVersionCatalog: Boolean,
    val warnings: List<String>
) {
    /** Best available package identifier. */
    val packageName: String?
        get() = applicationId ?: namespace ?: manifestPackage
}

/** A project managed by the app. */
data class AppProject(
    val id: String,
    val name: String,
    val source: ProjectSource,
    val createdAtMillis: Long,
    /** Set for imported projects. */
    val details: ImportedProjectDetails? = null,
    /** Absolute path of the project's source folder inside app-private storage. */
    val rootPath: String? = null
)
