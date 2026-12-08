package com.aiappbuilder.mobile.data.zip

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.aiappbuilder.mobile.domain.model.ImportException
import com.aiappbuilder.mobile.domain.model.ZipFileInfo
import com.aiappbuilder.mobile.domain.model.ZipInspection
import com.aiappbuilder.mobile.domain.model.ZipLimits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Read-only first pass over the ZIP. It never writes to disk. It
 *  - reads name and size of the picked document,
 *  - checks the ZIP signature, size, entry count and every entry path,
 *  - counts the REAL decompressed bytes (headers are never trusted) against the limits,
 *  - verifies the archive looks like an Android Studio project.
 */
class ZipInspector(private val context: Context) {

    suspend fun readFileInfo(uri: Uri): ZipFileInfo = withContext(Dispatchers.IO) {
        var name: String? = null
        var size = -1L
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) name = cursor.getString(nameIndex)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
        } catch (e: Exception) {
            // Some providers do not support querying; fall back below.
        }
        if (size < 0) {
            size = try {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
            } catch (e: Exception) {
                -1L
            }
        }
        val rawName = name
        val displayName = (rawName ?: uri.lastPathSegment ?: "selected.zip")
            .filter { !it.isISOControl() }
            .trim()
            .take(120)
            .ifBlank { "selected.zip" }
        ZipFileInfo(uriString = uri.toString(), displayName = displayName, sizeBytes = if (size < 0) -1L else size)
    }

    suspend fun inspect(
        uri: Uri,
        sizeBytes: Long,
        onProgress: (Float?) -> Unit
    ): ZipInspection = withContext(Dispatchers.IO) {
        if (sizeBytes == 0L) throw ImportException(ImportErrors.empty())
        if (sizeBytes > ZipLimits.MAX_ZIP_BYTES) throw ImportException(ImportErrors.zipTooLarge(sizeBytes))
        try {
            doInspect(uri, sizeBytes, onProgress)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ImportException) {
            throw e
        } catch (e: Exception) {
            throw ImportException(e.toImportError(), e)
        }
    }

    private suspend fun doInspect(
        uri: Uri,
        sizeBytes: Long,
        onProgress: (Float?) -> Unit
    ): ZipInspection {
        val paths = HashSet<String>()
        var entryTotal = 0
        var files = 0
        var directories = 0
        var skipped = 0
        var totalBytes = 0L
        var lastEmit = 0L
        val buffer = ByteArray(32 * 1024)

        withZipStream(context, uri) { zip, counting ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = zip.nextEntry ?: break
                entryTotal++
                if (entryTotal > ZipLimits.MAX_ENTRIES) throw ImportException(ImportErrors.tooManyEntries())

                when (val check = ZipEntryPaths.check(entry.name)) {
                    is ZipEntryPaths.Result.Ignored -> skipped++
                    is ZipEntryPaths.Result.Unsafe ->
                        throw ImportException(ImportErrors.unsafeEntry(entry.name, check.reason))
                    is ZipEntryPaths.Result.Ok -> {
                        if (!paths.add(check.path)) {
                            throw ImportException(ImportErrors.duplicateEntry(entry.name))
                        }
                        if (ZipEntryPaths.isDirectory(entry)) {
                            directories++
                        } else {
                            files++
                            var entryBytes = 0L
                            while (true) {
                                val n = zip.read(buffer)
                                if (n < 0) break
                                entryBytes += n
                                totalBytes += n
                                if (entryBytes > ZipLimits.MAX_ENTRY_BYTES) {
                                    throw ImportException(ImportErrors.fileTooLarge(entry.name))
                                }
                                if (totalBytes > ZipLimits.MAX_UNCOMPRESSED_BYTES) {
                                    throw ImportException(ImportErrors.contentTooLarge())
                                }
                                val consumed = counting.count
                                if (totalBytes > ZipLimits.RATIO_CHECK_MIN_BYTES && consumed > 0 &&
                                    totalBytes / consumed > ZipLimits.MAX_COMPRESSION_RATIO
                                ) {
                                    throw ImportException(ImportErrors.suspiciousCompression())
                                }
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= 100) {
                                    lastEmit = now
                                    currentCoroutineContext().ensureActive()
                                    onProgress(
                                        if (sizeBytes > 0) (consumed.toFloat() / sizeBytes).coerceIn(0f, 1f) else null
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (files == 0) throw ImportException(ImportErrors.empty())

        val hasSettings = ZipStructure.hasSettings(paths)
        if (!hasSettings) throw ImportException(ImportErrors.noSettingsFile())
        if (!ZipStructure.hasBuildFile(paths)) throw ImportException(ImportErrors.noBuildFile())
        if (!ZipStructure.hasAndroidManifest(paths)) throw ImportException(ImportErrors.noAndroidModule())

        return ZipInspection(
            entryCount = entryTotal,
            fileCount = files,
            directoryCount = directories,
            skippedEntries = skipped,
            totalUncompressedBytes = totalBytes,
            topLevelFolder = ZipStructure.topLevelFolder(paths),
            hasSettingsFile = true,
            hasBuildFile = true,
            hasAndroidManifest = true,
            hasSourceFolders = ZipStructure.hasSourceFolders(paths)
        )
    }
}

/** Name-based structure checks on the normalized entry paths of a ZIP. */
internal object ZipStructure {
    private val SETTINGS_FILES = setOf("settings.gradle", "settings.gradle.kts")
    private val BUILD_FILES = setOf("build.gradle", "build.gradle.kts")
    private val SOURCE_DIR = Regex("(^|/)src/main/(java|kotlin)/")

    private fun depth(path: String): Int = path.count { it == '/' }

    fun hasSettings(paths: Set<String>): Boolean = paths.any {
        it.substringAfterLast('/') in SETTINGS_FILES && depth(it) <= ZipLimits.PROJECT_ROOT_SEARCH_DEPTH
    }

    fun hasBuildFile(paths: Set<String>): Boolean = paths.any { it.substringAfterLast('/') in BUILD_FILES }

    fun hasAndroidManifest(paths: Set<String>): Boolean =
        paths.any { it == "src/main/AndroidManifest.xml" || it.endsWith("/src/main/AndroidManifest.xml") }

    fun hasSourceFolders(paths: Set<String>): Boolean = paths.any { SOURCE_DIR.containsMatchIn(it) }

    /** The single wrapper folder every entry lives in, or null if entries sit at several top-level places. */
    fun topLevelFolder(paths: Set<String>): String? {
        if (paths.none { it.contains('/') }) return null
        val first = paths.map { it.substringBefore('/') }.toSet()
        return if (first.size == 1) first.first() else null
    }
}
