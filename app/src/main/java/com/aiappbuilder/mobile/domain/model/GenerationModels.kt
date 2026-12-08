package com.aiappbuilder.mobile.domain.model

enum class CodeLanguage(val label: String) {
    KOTLIN("Kotlin"),
    JAVA("Java")
}

enum class UiFramework(val label: String) {
    COMPOSE("Jetpack Compose"),
    XML_VIEWS("XML Views")
}

/** What the user asks Gemini to build. */
data class GenerationRequest(
    val appName: String,
    val description: String,
    val language: CodeLanguage,
    val uiFramework: UiFramework,
    val minSdk: Int
) {
    /** Application ID / package the generated project must use. Derived from the app name, never from AI output. */
    val packageName: String
        get() = "com.example." + packageSlug(appName)

    /** Returns a user-facing problem description, or null when the request is valid. */
    fun validationError(): String? {
        val name = appName.trim()
        if (name.length < MIN_NAME || name.length > MAX_NAME) {
            return "The app name must be $MIN_NAME-$MAX_NAME characters long."
        }
        if (name.any { it.isISOControl() }) return "The app name contains invalid characters."
        val text = description.trim()
        if (text.length < MIN_DESCRIPTION) {
            return "Describe the app in at least $MIN_DESCRIPTION characters so the AI knows what to build."
        }
        if (text.length > MAX_DESCRIPTION) return "The description is limited to $MAX_DESCRIPTION characters."
        if (language == CodeLanguage.JAVA && uiFramework == UiFramework.COMPOSE) {
            return "Jetpack Compose requires Kotlin. Choose XML Views for Java."
        }
        if (minSdk !in MIN_SDK_RANGE) return "Minimum SDK must be between ${MIN_SDK_RANGE.first} and ${MIN_SDK_RANGE.last}."
        return null
    }

    companion object {
        const val MIN_NAME = 2
        const val MAX_NAME = 40
        const val MIN_DESCRIPTION = 15
        const val MAX_DESCRIPTION = 4000
        val MIN_SDK_RANGE = 21..34
        val MIN_SDK_OPTIONS = listOf(21, 23, 24, 26, 28, 29, 30, 31, 33, 34)

        private val JAVA_KEYWORDS = setOf(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
            "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
            "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
            "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
            "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void",
            "volatile", "while", "true", "false", "null", "fun", "val", "var", "object", "when", "in", "is"
        )

        /** Lower-case ASCII identifier for the last package segment ("My Todo App!" -> "mytodoapp"). */
        fun packageSlug(appName: String): String {
            var slug = appName.lowercase().filter { it in 'a'..'z' || it in '0'..'9' }.take(30)
            if (slug.isEmpty()) slug = "app"
            if (slug[0].isDigit()) slug = "app$slug"
            if (slug in JAVA_KEYWORDS) slug += "app"
            return slug
        }
    }
}

enum class GeneratedFileType(val id: String) {
    KOTLIN("kotlin"),
    JAVA("java"),
    XML("xml"),
    GRADLE("gradle"),
    PROPERTIES("properties"),
    TEXT("text");

    companion object {
        fun fromId(id: String): GeneratedFileType? = values().firstOrNull { it.id == id.trim().lowercase() }
    }
}

/** One file returned by the AI: relative path, type and COMPLETE content. */
data class GeneratedFile(
    val path: String,
    val type: GeneratedFileType,
    val content: String
)

/** Parsed (but NOT yet validated) AI answer. */
data class GeneratedProject(
    val appName: String?,
    val notes: String?,
    val files: List<GeneratedFile>
)

enum class GenerationStage { PREPARING, GENERATING, VALIDATING, WRITING, ANALYZING }

data class GenerationProgress(val stage: GenerationStage, val detail: String? = null)

enum class GenerationErrorKind {
    INVALID_REQUEST,
    NO_API_KEY,
    INVALID_API_KEY,
    PERMISSION_DENIED,
    QUOTA_EXCEEDED,
    MODEL_NOT_FOUND,
    BAD_REQUEST,
    NETWORK,
    TIMEOUT,
    SERVER,
    BLOCKED,
    TRUNCATED,
    INVALID_RESPONSE,
    INVALID_PROJECT,
    STORAGE,
    UNKNOWN
}

data class GenerationError(
    val kind: GenerationErrorKind,
    val title: String,
    val message: String,
    val retryable: Boolean
)

class GenerationException(val error: GenerationError, cause: Throwable? = null) :
    Exception(error.message, cause)

enum class GenerationStatus { SUCCESS, FAILED, CANCELLED }

/** One entry of the local generation history. Never contains API keys. */
data class GenerationRecord(
    val id: String,
    val createdAtMillis: Long,
    val appName: String,
    val prompt: String,
    val language: CodeLanguage,
    val uiFramework: UiFramework,
    val minSdk: Int,
    val status: GenerationStatus,
    val projectId: String?,
    val model: String?,
    val errorMessage: String?
)
