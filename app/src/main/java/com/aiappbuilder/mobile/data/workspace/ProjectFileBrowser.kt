package com.aiappbuilder.mobile.data.workspace

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files

data class FileEntry(
    val name: String,
    /** Path relative to the project's source folder, "/" separated. */
    val relativePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long
)

sealed interface FileContent {
    data class Text(val text: String, val sizeBytes: Long, val truncated: Boolean) : FileContent
    data class Binary(val sizeBytes: Long) : FileContent
}

/**
 * SAFE, READ-ONLY access to the files of a project. Every path is resolved against the project's source folder and must
 * stay inside it (canonical path check, symbolic links are refused). Nothing is ever written or executed.
 */
class ProjectFileBrowser(private val maxTextBytes: Int = 256 * 1024) {

    /** @throws IllegalArgumentException for paths outside the project or that are not folders. */
    suspend fun list(sourceRoot: File, relativePath: String): List<FileEntry> = withContext(Dispatchers.IO) {
        val dir = resolve(sourceRoot, relativePath)
        if (!dir.isDirectory) throw IllegalArgumentException("Not a folder")
        val prefix = if (relativePath.isEmpty()) "" else "$relativePath/"
        (dir.listFiles() ?: emptyArray())
            .filter { !Files.isSymbolicLink(it.toPath()) }
            .map { FileEntry(it.name, prefix + it.name, it.isDirectory, if (it.isFile) it.length() else 0L) }
            .sortedWith(compareBy<FileEntry>({ !it.isDirectory }, { it.name.lowercase() }))
            .take(MAX_ENTRIES)
    }

    /** @throws IllegalArgumentException for paths outside the project or that are not files. */
    suspend fun read(sourceRoot: File, relativePath: String): FileContent = withContext(Dispatchers.IO) {
        val file = resolve(sourceRoot, relativePath)
        if (!file.isFile) throw IllegalArgumentException("Not a file")
        val size = file.length()
        FileInputStream(file).use { input ->
            val limit = minOf(size, maxTextBytes.toLong()).toInt()
            val buffer = ByteArray(limit)
            var offset = 0
            while (offset < limit) {
                val n = input.read(buffer, offset, limit - offset)
                if (n < 0) break
                offset += n
            }
            val probe = minOf(offset, BINARY_PROBE_BYTES)
            if ((0 until probe).any { buffer[it] == 0.toByte() }) {
                FileContent.Binary(size)
            } else {
                FileContent.Text(String(buffer, 0, offset, Charsets.UTF_8), size, truncated = size > offset)
            }
        }
    }

    /** Resolves [relativePath] below [sourceRoot] or throws if it would leave it. */
    internal fun resolve(sourceRoot: File, relativePath: String): File {
        val root = sourceRoot.canonicalFile
        if (relativePath.isEmpty()) return root
        if (relativePath.contains('\\') || relativePath.startsWith("/") || relativePath.any { it.isISOControl() }) {
            throw IllegalArgumentException("Invalid path")
        }
        val segments = relativePath.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) throw IllegalArgumentException("Invalid path")
        val target = File(root, relativePath)
        if (Files.isSymbolicLink(target.toPath())) throw IllegalArgumentException("Symbolic links are not opened")
        val canonical = target.canonicalFile
        if (!canonical.path.startsWith(root.path + File.separator)) throw IllegalArgumentException("Invalid path")
        return canonical
    }

    private companion object {
        const val MAX_ENTRIES = 2000
        const val BINARY_PROBE_BYTES = 8192
    }
}
