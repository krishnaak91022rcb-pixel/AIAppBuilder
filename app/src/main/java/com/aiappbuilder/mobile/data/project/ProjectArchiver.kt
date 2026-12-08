package com.aiappbuilder.mobile.data.project

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Writes a project to a ZIP (export / backup). Build output, caches and anything that looks like signing material is NEVER
 * included. Restoring = importing the ZIP again through the existing, path-traversal-safe ZipImportService.
 */
object ProjectArchiver {
    private val SKIP_DIRS = setOf("build", ".gradle", ".idea", ".git", ".cxx", "node_modules")
    private val SKIP_NAMES = setOf("local.properties", "keystore.properties", ".DS_Store")
    private val SKIP_EXT = setOf("jks", "keystore", "p12", "pfx", "pem", "key", "apk", "aab")

    fun isExcluded(relativePath: String): Boolean {
        val parts = relativePath.split('/')
        if (parts.dropLast(1).any { it in SKIP_DIRS } || (parts.size >= 1 && parts.last() in SKIP_DIRS)) return true
        val name = parts.last()
        return name in SKIP_NAMES || name.substringAfterLast('.', "").lowercase() in SKIP_EXT
    }

    /** @return number of files written. */
    suspend fun export(sourceRoot: File, dest: File, rootFolderName: String, maxBytes: Long = 500L * 1024 * 1024): Int = withContext(Dispatchers.IO) {
        val root = sourceRoot.canonicalFile
        if (!root.isDirectory) throw IOException("Project folder not found")
        val tmp = File(dest.parentFile, dest.name + ".part")
        var count = 0
        var total = 0L
        try {
            ZipOutputStream(tmp.outputStream().buffered()).use { zip ->
                root.walkTopDown().onEnter { d -> d == root || d.name !in SKIP_DIRS }.forEach { f ->
                    if (!f.isFile || java.nio.file.Files.isSymbolicLink(f.toPath())) return@forEach
                    val rel = f.relativeTo(root).invariantSeparatorsPath
                    if (isExcluded(rel)) return@forEach
                    total += f.length()
                    if (total > maxBytes) throw IOException("The project is too large to export")
                    zip.putNextEntry(ZipEntry("${safeName(rootFolderName)}/$rel"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    count++
                }
            }
            if (!tmp.renameTo(dest)) { tmp.copyTo(dest, true) }
        } finally { tmp.delete() }
        count
    }

    fun safeName(n: String) = n.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('.', '_').ifEmpty { "project" }.take(60)
}
