package com.aiappbuilder.mobile.data.storage

import android.content.Context
import com.aiappbuilder.mobile.domain.model.AppProject
import com.aiappbuilder.mobile.domain.model.ImportedProjectDetails
import com.aiappbuilder.mobile.domain.model.ModuleInfo
import com.aiappbuilder.mobile.domain.model.ModuleType
import com.aiappbuilder.mobile.domain.model.ProjectSource
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Owns the on-disk layout of projects inside APP-PRIVATE storage (context.filesDir, not accessible to
 * other apps and not backed up):
 *
 * ```
 * files/projects/
 * ├── .staging/<id>/            temporary import work area (always deleted after an import / on next start)
 * └── <id>/                     one folder per project (id = random UUID, never derived from ZIP content)
 *     ├── project.json          metadata detected during import
 *     └── source/               the extracted Android Studio project (folder containing settings.gradle)
 * ```
 * Project folder names never come from the ZIP, so file names inside an archive can not influence them.
 */
class ProjectStorage(filesDir: File) {

    /** Production constructor: app-private files directory. */
    constructor(context: Context) : this(context.filesDir)

    private val baseDir = File(filesDir, "projects")
    private val stagingBase = File(baseDir, ".staging")

    fun newId(): String = UUID.randomUUID().toString()

    fun stagingDir(id: String): File = File(stagingBase, id)

    fun projectDir(id: String): File = File(baseDir, id)

    fun sourceDir(id: String): File = File(projectDir(id), SOURCE_DIR)

    /** Free bytes on the volume that holds the projects. */
    fun availableBytes(): Long {
        val target = if (baseDir.exists()) baseDir else (baseDir.parentFile ?: baseDir)
        return target.usableSpace
    }

    /** Leftover staging folders at this moment (from an import that was interrupted by a crash or process death). */
    fun snapshotStaging(): List<File> = stagingBase.listFiles()?.toList() ?: emptyList()

    fun loadAll(): List<AppProject> {
        val dirs = baseDir.listFiles() ?: return emptyList()
        return dirs
            .filter { it.isDirectory && ID_PATTERN.matches(it.name) }
            .mapNotNull { read(it.name) }
            .sortedByDescending { it.createdAtMillis }
    }

    fun read(id: String): AppProject? {
        if (!ID_PATTERN.matches(id)) return null
        val file = File(projectDir(id), METADATA_FILE)
        if (!file.isFile) return null
        return try {
            val json = JSONObject(file.readText(Charsets.UTF_8))
            projectFromJson(json, id)
        } catch (e: JSONException) {
            null
        } catch (e: IOException) {
            null
        }
    }

    /** Writes project.json into [folder] (a not yet published project folder). */
    fun writeMetadata(folder: File, project: AppProject) {
        val temp = File(folder, "$METADATA_FILE.tmp")
        val target = File(folder, METADATA_FILE)
        temp.writeText(projectToJson(project).toString(2), Charsets.UTF_8)
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
    }

    /** Atomically makes a fully prepared folder visible as project [id]. */
    fun publish(id: String, preparedFolder: File) {
        if (!ID_PATTERN.matches(id)) throw IOException("Invalid project id")
        if (!baseDir.isDirectory && !baseDir.mkdirs()) throw IOException("Cannot create the projects folder")
        val target = projectDir(id)
        if (target.exists()) throw IOException("Project folder already exists")
        if (!preparedFolder.renameTo(target)) throw IOException("Cannot move the project into place")
    }

    /**
     * Turns a prepared project root (inside the staging folder [staging]) into the visible project [id]:
     * moves it to `<final>/source`, writes `project.json` and publishes everything with one atomic rename.
     * Used for AI-generated projects; ZIP import has its own equivalent in ZipImportService.
     */
    fun publishFromStaging(id: String, staging: File, projectRoot: File, project: AppProject): AppProject {
        val finalDir = File(staging, "final")
        if (!finalDir.mkdirs()) throw IOException("Cannot create the project folder")
        val sourceDir = File(finalDir, SOURCE_DIR)
        if (!projectRoot.renameTo(sourceDir)) {
            if (!projectRoot.copyRecursively(sourceDir, overwrite = false)) {
                throw IOException("Cannot move the project files")
            }
        }
        writeMetadata(finalDir, project)
        publish(id, finalDir)
        return project.copy(rootPath = sourceDir(id).absolutePath)
    }

    /** Deletes a project folder. Returns true when it no longer exists. */
    fun delete(id: String): Boolean {
        if (!ID_PATTERN.matches(id)) return false
        val dir = projectDir(id)
        if (!dir.exists()) return true
        // Defence in depth: only ever delete something that really sits directly below the projects folder.
        if (dir.canonicalFile.parentFile != baseDir.canonicalFile) return false
        return dir.deleteRecursively()
    }

    // ---- JSON -------------------------------------------------------------------------------------------

    private fun projectToJson(project: AppProject): JSONObject = JSONObject().apply {
        put("schema", SCHEMA_VERSION)
        put("id", project.id)
        put("name", project.name)
        put("source", project.source.name)
        put("createdAt", project.createdAtMillis)
        project.details?.let { put("details", detailsToJson(it)) }
    }

    private fun detailsToJson(d: ImportedProjectDetails): JSONObject = JSONObject().apply {
        put("originalZipName", d.originalZipName)
        put("zipSizeBytes", d.zipSizeBytes)
        put("fileCount", d.fileCount)
        put("totalBytes", d.totalBytes)
        put("settingsFile", d.settingsFile)
        put("rootBuildFile", d.rootBuildFile ?: JSONObject.NULL)
        put("modules", JSONArray().also { array ->
            d.modules.forEach { m ->
                array.put(JSONObject().apply {
                    put("gradlePath", m.gradlePath)
                    put("relativeDir", m.relativeDir)
                    put("type", m.type.name)
                    put("buildFile", m.buildFile ?: JSONObject.NULL)
                })
            }
        })
        put("appModule", d.appModule ?: JSONObject.NULL)
        put("namespace", d.namespace ?: JSONObject.NULL)
        put("applicationId", d.applicationId ?: JSONObject.NULL)
        put("manifestPackage", d.manifestPackage ?: JSONObject.NULL)
        put("minSdk", d.minSdk ?: JSONObject.NULL)
        put("targetSdk", d.targetSdk ?: JSONObject.NULL)
        put("compileSdk", d.compileSdk ?: JSONObject.NULL)
        put("sourceFolders", JSONArray(d.sourceFolders))
        put("kotlinFileCount", d.kotlinFileCount)
        put("javaFileCount", d.javaFileCount)
        put("usesCompose", d.usesCompose)
        put("hasGradleWrapper", d.hasGradleWrapper)
        put("hasVersionCatalog", d.hasVersionCatalog)
        put("warnings", JSONArray(d.warnings))
    }

    private fun projectFromJson(json: JSONObject, id: String): AppProject {
        val source = try {
            ProjectSource.valueOf(json.optString("source", ProjectSource.IMPORTED_ZIP.name))
        } catch (e: IllegalArgumentException) {
            ProjectSource.IMPORTED_ZIP
        }
        val details = json.optJSONObject("details")?.let { detailsFromJson(it) }
        return AppProject(
            id = id,
            name = json.optString("name", "Imported project").ifBlank { "Imported project" },
            source = source,
            createdAtMillis = json.optLong("createdAt", 0L),
            details = details,
            rootPath = sourceDir(id).absolutePath
        )
    }

    private fun detailsFromJson(j: JSONObject): ImportedProjectDetails {
        val modules = ArrayList<ModuleInfo>()
        val moduleArray = j.optJSONArray("modules")
        if (moduleArray != null) {
            for (i in 0 until moduleArray.length()) {
                val m = moduleArray.optJSONObject(i) ?: continue
                val type = try {
                    ModuleType.valueOf(m.optString("type", ModuleType.OTHER.name))
                } catch (e: IllegalArgumentException) {
                    ModuleType.OTHER
                }
                modules += ModuleInfo(
                    gradlePath = m.optString("gradlePath"),
                    relativeDir = m.optString("relativeDir"),
                    type = type,
                    buildFile = m.stringOrNull("buildFile")
                )
            }
        }
        return ImportedProjectDetails(
            originalZipName = j.optString("originalZipName"),
            zipSizeBytes = j.optLong("zipSizeBytes", -1L),
            fileCount = j.optInt("fileCount", 0),
            totalBytes = j.optLong("totalBytes", 0L),
            settingsFile = j.optString("settingsFile"),
            rootBuildFile = j.stringOrNull("rootBuildFile"),
            modules = modules,
            appModule = j.stringOrNull("appModule"),
            namespace = j.stringOrNull("namespace"),
            applicationId = j.stringOrNull("applicationId"),
            manifestPackage = j.stringOrNull("manifestPackage"),
            minSdk = j.intOrNull("minSdk"),
            targetSdk = j.intOrNull("targetSdk"),
            compileSdk = j.intOrNull("compileSdk"),
            sourceFolders = j.stringList("sourceFolders"),
            kotlinFileCount = j.optInt("kotlinFileCount", 0),
            javaFileCount = j.optInt("javaFileCount", 0),
            usesCompose = j.optBoolean("usesCompose", false),
            hasGradleWrapper = j.optBoolean("hasGradleWrapper", false),
            hasVersionCatalog = j.optBoolean("hasVersionCatalog", false),
            warnings = j.stringList("warnings")
        )
    }

    private fun JSONObject.stringOrNull(name: String): String? =
        if (has(name) && !isNull(name)) optString(name).takeIf { it.isNotBlank() } else null

    private fun JSONObject.intOrNull(name: String): Int? =
        if (has(name) && !isNull(name)) optInt(name) else null

    private fun JSONObject.stringList(name: String): List<String> {
        val array = optJSONArray(name) ?: return emptyList()
        val list = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val value = array.optString(i, "")
            if (value.isNotEmpty()) list += value
        }
        return list
    }

    private companion object {
        const val SOURCE_DIR = "source"
        const val METADATA_FILE = "project.json"
        const val SCHEMA_VERSION = 1
        val ID_PATTERN = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    }
}
