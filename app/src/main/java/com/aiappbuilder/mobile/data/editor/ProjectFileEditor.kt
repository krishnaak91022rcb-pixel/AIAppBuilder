package com.aiappbuilder.mobile.data.editor

import com.aiappbuilder.mobile.data.workspace.ProjectFileBrowser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * WRITE access to project files. Every path goes through [ProjectFileBrowser.resolve] (stays inside the project,
 * no symlinks). Writes are atomic (temp file + rename) and the previous content is stored in [versions] first.
 */
class ProjectFileEditor(
    private val browser: ProjectFileBrowser,
    private val versions: VersionStore,
    private val maxFileBytes: Int = 1024 * 1024
) {
    /** Saves [text] to an existing or new file. Returns true when the file content changed. */
    suspend fun write(sourceRoot: File, relativePath: String, text: String): Boolean = withContext(Dispatchers.IO) {
        require(relativePath.isNotEmpty()) { "Invalid path" }
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size > maxFileBytes) throw IllegalArgumentException("File is too large to edit (max ${maxFileBytes / 1024} KB)")
        val target = browser.resolve(sourceRoot, relativePath)
        if (target.isDirectory) throw IllegalArgumentException("Path is a folder")
        val previous = if (target.isFile) target.readText(Charsets.UTF_8) else null
        if (previous == text) return@withContext false
        if (previous != null) versions.save(relativePath, previous)
        target.parentFile?.let { if (!it.isDirectory && !it.mkdirs()) throw IOException("Cannot create the folder") }
        val temp = File(target.parentFile, "." + target.name + ".tmp")
        temp.writeBytes(bytes)
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        true
    }

    suspend fun createFile(sourceRoot: File, relativePath: String, content: String = "") = withContext(Dispatchers.IO) {
        validateName(relativePath)
        val target = browser.resolve(sourceRoot, relativePath)
        if (target.exists()) throw IllegalArgumentException("Already exists")
        target.parentFile?.let { if (!it.isDirectory && !it.mkdirs()) throw IOException("Cannot create the folder") }
        target.writeText(content, Charsets.UTF_8)
    }

    suspend fun createFolder(sourceRoot: File, relativePath: String) = withContext(Dispatchers.IO) {
        validateName(relativePath)
        val target = browser.resolve(sourceRoot, relativePath)
        if (target.exists()) throw IllegalArgumentException("Already exists")
        if (!target.mkdirs()) throw IOException("Cannot create the folder")
    }

    suspend fun rename(sourceRoot: File, fromPath: String, toPath: String) = withContext(Dispatchers.IO) {
        validateName(toPath)
        val from = browser.resolve(sourceRoot, fromPath)
        val to = browser.resolve(sourceRoot, toPath)
        if (!from.exists()) throw IllegalArgumentException("Source does not exist")
        if (to.exists()) throw IllegalArgumentException("Target already exists")
        to.parentFile?.let { if (!it.isDirectory && !it.mkdirs()) throw IOException("Cannot create the folder") }
        if (!from.renameTo(to)) throw IOException("Rename failed")
    }

    /** Deletes a file or folder inside the project (never the project root itself). */
    suspend fun delete(sourceRoot: File, relativePath: String) = withContext(Dispatchers.IO) {
        require(relativePath.isNotEmpty()) { "Cannot delete the project root" }
        val target = browser.resolve(sourceRoot, relativePath)
        if (!target.exists()) throw IllegalArgumentException("Does not exist")
        if (target.isFile) versions.save(relativePath, target.readText(Charsets.UTF_8))
        if (!target.deleteRecursively()) throw IOException("Delete failed")
    }

    fun listVersions(relativePath: String): List<FileVersion> = versions.list(relativePath)

    /** Restores an older version (the current content is kept as a new version first). */
    suspend fun restore(sourceRoot: File, relativePath: String, versionId: String) {
        val old = versions.read(relativePath, versionId) ?: throw IllegalArgumentException("Version not found")
        write(sourceRoot, relativePath, old)
    }

    private fun validateName(relativePath: String) {
        require(relativePath.isNotEmpty()) { "Name is empty" }
        val last = relativePath.substringAfterLast('/')
        require(last.length <= 200 && last.none { it in "<>:\"|?*" }) { "Invalid file name" }
    }
}
