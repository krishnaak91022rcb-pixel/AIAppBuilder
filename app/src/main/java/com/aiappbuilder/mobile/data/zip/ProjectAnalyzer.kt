package com.aiappbuilder.mobile.data.zip

import com.aiappbuilder.mobile.domain.model.ImportException
import com.aiappbuilder.mobile.domain.model.ImportedProjectDetails
import com.aiappbuilder.mobile.domain.model.ModuleInfo
import com.aiappbuilder.mobile.domain.model.ModuleType
import com.aiappbuilder.mobile.domain.model.ZipLimits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

/**
 * Inspects an extracted folder and detects: the real project root (the folder holding settings.gradle(.kts)),
 * project name, Gradle modules and their types, the app module, package information and source folders.
 *
 * Detection is based on reading the Gradle / manifest files as TEXT. Gradle scripts are never executed,
 * so unusual setups (custom project dirs, convention plugins, values from version catalogs) can be missed;
 * missing values are reported as "not detected" and never invented.
 */
class ProjectAnalyzer {

    data class Result(
        val projectRoot: File,
        val name: String,
        val details: ImportedProjectDetails
    )

    suspend fun analyze(extractedDir: File, zipDisplayName: String, zipSizeBytes: Long): Result =
        withContext(Dispatchers.IO) { doAnalyze(extractedDir, zipDisplayName, zipSizeBytes) }

    private suspend fun doAnalyze(extractedDir: File, zipDisplayName: String, zipSizeBytes: Long): Result {
        val warnings = ArrayList<String>()

        // 1. Project root
        val roots = findProjectRoots(extractedDir)
        if (roots.isEmpty()) throw ImportException(ImportErrors.noSettingsFile())
        val root = roots.first()
        if (roots.size > 1) {
            warnings += "Several Gradle projects were found in the ZIP. Only \"${relative(extractedDir, root)}\" was imported."
        }
        val rootCanonical = root.canonicalFile

        val settingsFile = SETTINGS_NAMES.map { File(root, it) }.first { it.isFile }
        val settingsText = stripComments(readLimited(settingsFile))
        val rootBuild = BUILD_NAMES.map { File(root, it) }.firstOrNull { it.isFile }
        if (rootBuild == null) warnings += "No root build.gradle(.kts) was found."

        // 2. Modules
        val declared = parseIncludes(settingsText)
        val candidates: List<Pair<String, String>> = if (declared.isNotEmpty()) {
            declared.map { it to it.trim(':').replace(':', '/') }
        } else {
            warnings += "settings.gradle(.kts) has no include(...) statements; modules were detected from folders."
            (root.listFiles() ?: emptyArray())
                .filter { it.isDirectory && BUILD_NAMES.any { name -> File(it, name).isFile } }
                .sortedBy { it.name }
                .map { ":${it.name}" to it.name }
        }

        val modules = ArrayList<ModuleInfo>()
        val moduleTexts = HashMap<String, String>()
        for ((gradlePath, relDir) in candidates) {
            currentCoroutineContext().ensureActive()
            if (relDir.isEmpty()) continue
            val dir = File(root, relDir)
            val dirCanonical = dir.canonicalFile
            if (!dirCanonical.path.startsWith(rootCanonical.path + File.separator)) {
                warnings += "Module \"$gradlePath\" points outside the project and was ignored."
                continue
            }
            if (!dir.isDirectory) {
                warnings += "Module \"$gradlePath\" is declared in settings but its folder was not found."
                continue
            }
            val buildFile = BUILD_NAMES.map { File(dir, it) }.firstOrNull { it.isFile }
            val text = if (buildFile != null) stripComments(readLimited(buildFile)) else ""
            val hasManifest = File(dir, "src/main/AndroidManifest.xml").isFile
            val type = when {
                APPLICATION_PLUGIN.containsMatchIn(text) -> ModuleType.APPLICATION
                LIBRARY_PLUGIN.containsMatchIn(text) -> ModuleType.LIBRARY
                DYNAMIC_FEATURE_PLUGIN.containsMatchIn(text) -> ModuleType.DYNAMIC_FEATURE
                hasManifest -> ModuleType.ANDROID_UNKNOWN
                else -> ModuleType.OTHER
            }
            modules += ModuleInfo(
                gradlePath = gradlePath,
                relativeDir = relDir,
                type = type,
                buildFile = buildFile?.let { relative(root, it) }
            )
            moduleTexts[relDir] = text
        }

        // 3. App module
        val applicationModules = modules.filter { it.type == ModuleType.APPLICATION }
        val app: ModuleInfo = applicationModules.firstOrNull { it.relativeDir == "app" }
            ?: applicationModules.firstOrNull()
            ?: modules.firstOrNull { it.relativeDir == "app" && it.type == ModuleType.ANDROID_UNKNOWN }?.also {
                warnings += "The plugin of module \"${it.gradlePath}\" could not be confirmed as com.android.application."
            }
            ?: throw ImportException(ImportErrors.noAppModule())
        val appDir = File(root, app.relativeDir)
        val appText = moduleTexts[app.relativeDir].orEmpty()
        if (applicationModules.size > 1) {
            warnings += "More than one application module exists; \"${app.gradlePath}\" is treated as the main app."
        }

        // 4. Package information
        val namespace = NAMESPACE.find(appText)?.groupValues?.get(1)
        val applicationId = APPLICATION_ID.find(appText)?.groupValues?.get(1)
        val manifestFile = File(appDir, "src/main/AndroidManifest.xml")
        val manifestPackage = if (manifestFile.isFile) {
            MANIFEST_PACKAGE.find(readLimited(manifestFile, 512 * 1024))?.groupValues?.get(1)
        } else {
            warnings += "The app module has no src/main/AndroidManifest.xml."
            null
        }
        if (namespace == null && applicationId == null && manifestPackage == null) {
            warnings += "The package name could not be detected from the Gradle files or the manifest."
        }
        val minSdk = findInt(MIN_SDK, appText)
        val targetSdk = findInt(TARGET_SDK, appText)
        val compileSdk = findInt(COMPILE_SDK, appText)

        // 5. Source folders of the app module
        val sourceFolders = SOURCE_FOLDER_CANDIDATES
            .filter { File(appDir, it).exists() }
            .map { "${app.relativeDir}/$it" }
        if (sourceFolders.none { it.contains("/src/main/java") || it.contains("/src/main/kotlin") }) {
            warnings += "The app module has no src/main/java or src/main/kotlin folder."
        }

        // 6. Whole-project statistics
        var fileCount = 0
        var totalBytes = 0L
        var kotlinFiles = 0
        var javaFiles = 0
        val srcMarker = File.separator + "src" + File.separator
        for (file in root.walkTopDown()) {
            currentCoroutineContext().ensureActive()
            if (!file.isFile) continue
            fileCount++
            totalBytes += file.length()
            if (file.path.contains(srcMarker)) {
                when (file.extension.lowercase()) {
                    "kt" -> kotlinFiles++
                    "java" -> javaFiles++
                }
            }
        }

        val usesCompose = COMPOSE_ENABLED.containsMatchIn(appText) || appText.contains("androidx.compose")
        val hasWrapper = File(root, "gradlew").isFile || File(root, "gradle/wrapper/gradle-wrapper.properties").isFile
        val hasCatalog = File(root, "gradle/libs.versions.toml").isFile

        val details = ImportedProjectDetails(
            originalZipName = zipDisplayName,
            zipSizeBytes = zipSizeBytes,
            fileCount = fileCount,
            totalBytes = totalBytes,
            settingsFile = relative(root, settingsFile),
            rootBuildFile = rootBuild?.let { relative(root, it) },
            modules = modules,
            appModule = app.gradlePath,
            namespace = namespace,
            applicationId = applicationId,
            manifestPackage = manifestPackage,
            minSdk = minSdk,
            targetSdk = targetSdk,
            compileSdk = compileSdk,
            sourceFolders = sourceFolders,
            kotlinFileCount = kotlinFiles,
            javaFileCount = javaFiles,
            usesCompose = usesCompose,
            hasGradleWrapper = hasWrapper,
            hasVersionCatalog = hasCatalog,
            warnings = warnings
        )

        // 7. Project name: rootProject.name > wrapper folder name > ZIP file name
        val nameFromSettings = ROOT_PROJECT_NAME.find(settingsText)?.groupValues?.get(1)
        val rawName = nameFromSettings?.takeIf { it.isNotBlank() }
            ?: root.name.takeIf { root.canonicalFile != extractedDir.canonicalFile && it.isNotBlank() }
            ?: zipDisplayName.let { if (it.endsWith(".zip", ignoreCase = true)) it.dropLast(4) else it }
        return Result(projectRoot = root, name = sanitizeName(rawName), details = details)
    }

    /** Breadth-first search for folders containing settings.gradle(.kts), shallowest first. */
    private suspend fun findProjectRoots(base: File): List<File> {
        var level: List<File> = listOf(base)
        for (depth in 0..ZipLimits.PROJECT_ROOT_SEARCH_DEPTH) {
            currentCoroutineContext().ensureActive()
            val hits = level.filter { dir -> SETTINGS_NAMES.any { File(dir, it).isFile } }
            if (hits.isNotEmpty()) return hits.sortedBy { it.name }
            if (depth < ZipLimits.PROJECT_ROOT_SEARCH_DEPTH) {
                level = level.flatMap { dir ->
                    (dir.listFiles() ?: emptyArray())
                        .filter { it.isDirectory && it.name !in SKIPPED_DIRS }
                        .sortedBy { it.name }
                }
            }
        }
        return emptyList()
    }

    private fun parseIncludes(settingsText: String): List<String> {
        val result = LinkedHashSet<String>()
        for (match in INCLUDE_STATEMENT.findAll(settingsText)) {
            for (quoted in QUOTED.findAll(match.groupValues[1])) {
                val path = quoted.groupValues[1].trim()
                if (path.isNotEmpty() && path != ":") {
                    result += if (path.startsWith(":")) path else ":$path"
                }
            }
        }
        return result.toList()
    }

    private fun stripComments(source: String): String =
        source.replace(BLOCK_COMMENT, "")
            .lineSequence()
            .joinToString("\n") { line -> if (line.trimStart().startsWith("//")) "" else line }

    private fun findInt(regex: Regex, text: String): Int? =
        regex.find(text)?.groupValues?.get(1)?.toIntOrNull()

    private fun relative(base: File, file: File): String = file.relativeTo(base).path.replace(File.separatorChar, '/')

    private fun sanitizeName(raw: String): String =
        raw.filter { !it.isISOControl() }.trim().take(80).ifBlank { "Imported project" }

    /** Reads at most [maxBytes] of a text file (Gradle files are small; this bounds memory use). */
    private fun readLimited(file: File, maxBytes: Int = 1_000_000): String {
        val limit = minOf(file.length(), maxBytes.toLong()).toInt()
        if (limit <= 0) return ""
        return FileInputStream(file).use { input ->
            val buffer = ByteArray(limit)
            var offset = 0
            while (offset < limit) {
                val n = input.read(buffer, offset, limit - offset)
                if (n < 0) break
                offset += n
            }
            String(buffer, 0, offset, Charsets.UTF_8)
        }
    }

    private companion object {
        val SETTINGS_NAMES = listOf("settings.gradle.kts", "settings.gradle")
        val BUILD_NAMES = listOf("build.gradle.kts", "build.gradle")
        val SKIPPED_DIRS = setOf("build", ".git", ".gradle", ".idea", "node_modules")
        val SOURCE_FOLDER_CANDIDATES = listOf(
            "src/main/java",
            "src/main/kotlin",
            "src/main/res",
            "src/main/assets",
            "src/main/AndroidManifest.xml",
            "src/test",
            "src/androidTest"
        )

        val BLOCK_COMMENT = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)
        val INCLUDE_STATEMENT = Regex("""\binclude\s*\(?\s*((?:["'][^"']+["']\s*,?\s*)+)""")
        val QUOTED = Regex("""["']([^"']+)["']""")
        val ROOT_PROJECT_NAME = Regex("""rootProject\.name\s*=\s*["']([^"']+)["']""")

        val APPLICATION_PLUGIN = Regex("""\bandroid[._-]?application\b""", RegexOption.IGNORE_CASE)
        val LIBRARY_PLUGIN = Regex("""\bandroid[._-]?library\b""", RegexOption.IGNORE_CASE)
        val DYNAMIC_FEATURE_PLUGIN = Regex("""\b(android[._-]?)?dynamic[._-]?feature\b""", RegexOption.IGNORE_CASE)

        val NAMESPACE = Regex("""\bnamespace\s*=?\s*["']([^"']+)["']""")
        val APPLICATION_ID = Regex("""\bapplicationId\s*=?\s*["']([^"']+)["']""")
        val MIN_SDK = Regex("""\bminSdk(?:Version)?\s*=?\s*(\d+)""")
        val TARGET_SDK = Regex("""\btargetSdk(?:Version)?\s*=?\s*(\d+)""")
        val COMPILE_SDK = Regex("""\bcompileSdk(?:Version)?\s*=?\s*(\d+)""")
        val COMPOSE_ENABLED = Regex("""\bcompose\s*=\s*true\b""")
        val MANIFEST_PACKAGE = Regex("""<manifest[^>]*?\bpackage\s*=\s*["']([^"']+)["']""", RegexOption.DOT_MATCHES_ALL)
    }
}
