package com.aiappbuilder.mobile.data.editor

import java.io.File
import java.security.MessageDigest

data class FileVersion(val id: String, val timestampMillis: Long, val sizeBytes: Long)

/**
 * Keeps older copies of edited files so a change can be reviewed and restored. Lives OUTSIDE the project source folder
 * (so it is never uploaded, zipped or built). Layout: `<dir>/<sha256(relativePath)>/<millis>-<seq>.snap`.
 */
class VersionStore(private val dir: File, private val maxPerFile: Int = 30, private val clock: () -> Long = System::currentTimeMillis) {

    private var seq = 0

    @Synchronized
    fun save(relativePath: String, text: String): FileVersion {
        val folder = folderFor(relativePath)
        if (!folder.isDirectory && !folder.mkdirs()) throw java.io.IOException("Cannot create the version folder")
        val ts = clock()
        val id = "$ts-${seq++}"
        val file = File(folder, "$id.snap")
        file.writeText(text, Charsets.UTF_8)
        prune(folder)
        return FileVersion(id, ts, file.length())
    }

    /** Newest first. */
    fun list(relativePath: String): List<FileVersion> {
        val files = folderFor(relativePath).listFiles { f -> f.isFile && f.name.endsWith(".snap") } ?: return emptyList()
        return files.mapNotNull { f ->
            val id = f.name.removeSuffix(".snap")
            val ts = id.substringBefore('-').toLongOrNull() ?: return@mapNotNull null
            FileVersion(id, ts, f.length())
        }.sortedWith(compareByDescending<FileVersion> { it.timestampMillis }.thenByDescending { it.id.length }.thenByDescending { it.id })
    }

    fun read(relativePath: String, id: String): String? {
        if (!ID.matches(id)) return null
        val file = File(folderFor(relativePath), "$id.snap")
        return if (file.isFile) file.readText(Charsets.UTF_8) else null
    }

    fun deleteAll(relativePath: String) {
        folderFor(relativePath).deleteRecursively()
    }

    private fun prune(folder: File) {
        val files = folder.listFiles { f -> f.name.endsWith(".snap") } ?: return
        if (files.size <= maxPerFile) return
        files.sortedBy { it.lastModified() }.take(files.size - maxPerFile).forEach { it.delete() }
    }

    private fun folderFor(relativePath: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(relativePath.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }.take(32)
        return File(dir, hash)
    }

    private companion object {
        val ID = Regex("[0-9]+-[0-9]+")
    }
}
