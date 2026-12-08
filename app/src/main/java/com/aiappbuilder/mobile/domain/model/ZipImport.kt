package com.aiappbuilder.mobile.domain.model

/** Basic facts about the file the user picked with the system file picker. */
data class ZipFileInfo(
    val uriString: String,
    val displayName: String,
    /** Size in bytes, or -1 when the provider does not report it. */
    val sizeBytes: Long
)

/** Result of the read-only validation pass over a ZIP (nothing is written to disk). */
data class ZipInspection(
    val entryCount: Int,
    val fileCount: Int,
    val directoryCount: Int,
    val skippedEntries: Int,
    val totalUncompressedBytes: Long,
    /** Name of the single wrapper folder that contains everything, if there is one. */
    val topLevelFolder: String?,
    val hasSettingsFile: Boolean,
    val hasBuildFile: Boolean,
    val hasAndroidManifest: Boolean,
    val hasSourceFolders: Boolean
)

enum class ImportStage { EXTRACTING, ANALYZING, SAVING }

data class ImportProgress(
    val stage: ImportStage,
    /** 0f..1f, or null when the progress cannot be measured (indeterminate). */
    val fraction: Float?,
    val detail: String? = null
)

enum class ImportErrorCode {
    CANNOT_OPEN,
    EMPTY_FILE,
    NOT_A_ZIP,
    CORRUPT_ZIP,
    ENCRYPTED_ZIP,
    ZIP_TOO_LARGE,
    CONTENT_TOO_LARGE,
    FILE_TOO_LARGE,
    TOO_MANY_ENTRIES,
    SUSPICIOUS_COMPRESSION,
    UNSAFE_ENTRY,
    DUPLICATE_ENTRY,
    NO_SETTINGS_FILE,
    NO_BUILD_FILE,
    NO_ANDROID_MODULE,
    NO_APP_MODULE,
    INSUFFICIENT_STORAGE,
    STORAGE_ERROR,
    UNKNOWN
}

/** A user-facing import failure: a short title plus an explanation of what to do. */
data class ImportError(
    val code: ImportErrorCode,
    val title: String,
    val message: String
)

class ImportException(val error: ImportError, cause: Throwable? = null) :
    Exception(error.message, cause)
