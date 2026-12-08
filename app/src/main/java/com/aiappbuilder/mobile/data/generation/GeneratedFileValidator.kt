package com.aiappbuilder.mobile.data.generation

import com.aiappbuilder.mobile.domain.model.CodeLanguage
import com.aiappbuilder.mobile.domain.model.GeneratedFile
import com.aiappbuilder.mobile.domain.model.GeneratedFileType
import com.aiappbuilder.mobile.domain.model.GeneratedProject
import com.aiappbuilder.mobile.domain.model.GenerationError
import com.aiappbuilder.mobile.domain.model.GenerationErrorKind
import com.aiappbuilder.mobile.domain.model.GenerationException
import com.aiappbuilder.mobile.domain.model.GenerationRequest

/**
 * Validates EVERYTHING the AI returned before a single byte is written:
 * paths (absolute, "..", backslashes, hidden or forbidden names), duplicates, file types, size limits,
 * secrets and the minimum structure of an Android project.
 */
class GeneratedFileValidator(private val limits: Limits = Limits()) {

    data class Limits(
        val maxFiles: Int = 250,
        val maxFileBytes: Int = 512 * 1024,
        val maxTotalBytes: Int = 4 * 1024 * 1024,
        val maxPathLength: Int = 200,
        val maxSegmentLength: Int = 100,
        val maxDepth: Int = 16
    )

    /** Returns the files when everything is valid, otherwise throws a [GenerationException] listing the problems. */
    fun validate(project: GeneratedProject, request: GenerationRequest): List<GeneratedFile> {
        val issues = check(project, request)
        if (issues.isNotEmpty()) {
            val shown = issues.take(MAX_ISSUES_SHOWN).joinToString("\n") { "• $it" }
            val more = if (issues.size > MAX_ISSUES_SHOWN) "\n• …and ${issues.size - MAX_ISSUES_SHOWN} more" else ""
            throw GenerationException(
                GenerationError(
                    kind = GenerationErrorKind.INVALID_PROJECT,
                    title = "The generated project was rejected",
                    message = "The AI answer did not pass validation and nothing was saved:\n$shown$more",
                    retryable = true
                )
            )
        }
        return project.files
    }

    /** All problems found, empty when the project is acceptable. */
    fun check(project: GeneratedProject, request: GenerationRequest): List<String> {
        val issues = ArrayList<String>()
        val files = project.files

        if (files.isEmpty()) issues += "The project contains no files."
        if (files.size > limits.maxFiles) issues += "Too many files (${files.size}, maximum ${limits.maxFiles})."

        val seen = HashMap<String, String>()
        var totalBytes = 0L
        for (file in files) {
            val pathProblem = validatePath(file.path)
            if (pathProblem != null) {
                issues += "\"${display(file.path)}\": $pathProblem"
                continue
            }
            val key = file.path.lowercase()
            val previous = seen.put(key, file.path)
            if (previous != null) {
                issues += "Duplicate path: \"${display(file.path)}\"."
                continue
            }

            val extension = file.path.substringAfterLast('.', "").lowercase()
            val fileName = file.path.substringAfterLast('/')
            if (fileName != ".gitignore" && extension !in ALLOWED_EXTENSIONS) {
                issues += "\"${display(file.path)}\": file type \".$extension\" is not allowed."
            }
            val expected = expectedType(extension)
            if (expected != null && expected != file.type) {
                issues += "\"${display(file.path)}\": declared type \"${file.type.id}\" does not match the extension."
            }

            if (file.content.isBlank()) issues += "\"${display(file.path)}\": the file is empty."
            if (file.content.indexOf('\u0000') >= 0) issues += "\"${display(file.path)}\": contains binary data."
            val bytes = file.content.toByteArray(Charsets.UTF_8).size
            totalBytes += bytes
            if (bytes > limits.maxFileBytes) {
                issues += "\"${display(file.path)}\": file is larger than ${limits.maxFileBytes / 1024} KB."
            }
            if (API_KEY_PATTERN.containsMatchIn(file.content)) {
                issues += "\"${display(file.path)}\": contains what looks like an API key."
            }

            val inSource = file.path.contains("/src/") || file.path.startsWith("src/")
            if (inSource && request.language == CodeLanguage.JAVA && extension == "kt") {
                issues += "\"${display(file.path)}\": Kotlin source was returned although Java was selected."
            }
            if (inSource && request.language == CodeLanguage.KOTLIN && extension == "java") {
                issues += "\"${display(file.path)}\": Java source was returned although Kotlin was selected."
            }
        }
        if (totalBytes > limits.maxTotalBytes) {
            issues += "The project is larger than ${limits.maxTotalBytes / (1024 * 1024)} MB in total."
        }

        // A file may not also be a folder of another file.
        val lowerPaths = seen.keys
        for (path in lowerPaths) {
            var index = path.indexOf('/')
            while (index >= 0) {
                val parent = path.substring(0, index)
                if (parent in lowerPaths) issues += "\"${display(seen[parent] ?: parent)}\" is used as a file and as a folder."
                index = path.indexOf('/', index + 1)
            }
        }

        if (issues.isEmpty()) issues += structureIssues(lowerPaths)
        return issues
    }

    /** Null when [path] is acceptable, otherwise the reason it is rejected. */
    fun validatePath(path: String): String? {
        if (path.isEmpty()) return "empty path"
        if (path.length > limits.maxPathLength) return "path is too long"
        if (path.any { it.isISOControl() }) return "contains control characters"
        if (path.contains('\\')) return "contains a backslash"
        if (path.startsWith("/")) return "absolute path"
        if (DRIVE_LETTER.containsMatchIn(path)) return "absolute (drive) path"
        if (path.trim() != path) return "leading or trailing whitespace"

        val segments = path.split('/')
        if (segments.size > limits.maxDepth) return "nested too deeply"
        for ((index, segment) in segments.withIndex()) {
            if (segment.isEmpty()) return "empty path segment"
            if (segment == "." || segment == "..") return "relative path segment (\"$segment\")"
            if (segment.length > limits.maxSegmentLength) return "name is too long"
            if (segment.endsWith(".") || segment.endsWith(" ")) return "invalid name"
            if (segment.startsWith(".") && !(index == segments.lastIndex && segment == ".gitignore")) {
                return "hidden files and folders are not allowed"
            }
        }
        val name = segments.last()
        if (name in FORBIDDEN_NAMES) return "\"$name\" is not allowed"
        if (segments.first() == "build" && segments.size > 1) return "build output folders are not allowed"
        return null
    }

    private fun structureIssues(lowerPaths: Set<String>): List<String> {
        val issues = ArrayList<String>()
        fun has(vararg candidates: String) = candidates.any { it in lowerPaths }
        if (!has("settings.gradle.kts", "settings.gradle")) issues += "settings.gradle(.kts) is missing."
        if (!has("build.gradle.kts", "build.gradle")) issues += "The root build.gradle(.kts) is missing."
        if (!has("app/build.gradle.kts", "app/build.gradle")) issues += "app/build.gradle(.kts) is missing."
        if (!has("app/src/main/androidmanifest.xml")) issues += "app/src/main/AndroidManifest.xml is missing."
        val hasSource = lowerPaths.any {
            it.startsWith("app/src/main/") && (it.endsWith(".kt") || it.endsWith(".java"))
        }
        if (!hasSource) issues += "The project has no application source code (.kt or .java) under app/src/main."
        return issues
    }

    private fun expectedType(extension: String): GeneratedFileType? = when (extension) {
        "kt" -> GeneratedFileType.KOTLIN
        "java" -> GeneratedFileType.JAVA
        "xml" -> GeneratedFileType.XML
        "gradle", "kts" -> GeneratedFileType.GRADLE
        "properties" -> GeneratedFileType.PROPERTIES
        else -> null
    }

    private fun display(path: String): String =
        path.take(80).map { if (it.isISOControl()) '?' else it }.joinToString("")

    companion object {
        private const val MAX_ISSUES_SHOWN = 8
        private val DRIVE_LETTER = Regex("^[A-Za-z]:")
        private val API_KEY_PATTERN = Regex("AIza[0-9A-Za-z_\\-]{35}")
        private val ALLOWED_EXTENSIONS = setOf(
            "kt", "kts", "java", "xml", "gradle", "properties", "pro", "txt", "md", "json", "toml"
        )
        private val FORBIDDEN_NAMES = setOf(
            "local.properties", "gradlew", "gradlew.bat", "gradle-wrapper.jar"
        )
    }
}
