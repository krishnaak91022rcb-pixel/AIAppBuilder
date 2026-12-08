package com.aiappbuilder.mobile.data.zip

import android.content.Context
import android.net.Uri
import com.aiappbuilder.mobile.domain.model.ImportException
import com.aiappbuilder.mobile.domain.model.ZipLimits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Second pass: writes the ZIP into a fresh, empty staging folder.
 *
 * Safety measures (the archive is re-validated here, it is never trusted just because pass 1 succeeded):
 *  - every entry name goes through [ZipEntryPaths] (no absolute paths, drive letters or "..");
 *  - the resolved canonical target must stay inside the destination folder (zip-slip protection);
 *  - existing files are never overwritten (duplicate / file-vs-folder conflicts abort the import);
 *  - symbolic links and permissions are never created: every entry becomes a plain file or folder;
 *  - real decompressed bytes are counted against per-file, total and compression-ratio limits;
 *  - entry count is limited;
 *  - cancellation is honoured between chunks.
 */
class SafeZipExtractor(private val context: Context) {

    data class Result(val fileCount: Int, val totalBytes: Long)

    suspend fun extract(
        uri: Uri,
        destDir: File,
        zipSizeBytes: Long,
        onProgress: (fraction: Float?, detail: String) -> Unit
    ): Result = withContext(Dispatchers.IO) {
        try {
            doExtract(uri, destDir, zipSizeBytes, onProgress)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ImportException) {
            throw e
        } catch (e: Exception) {
            throw ImportException(e.toImportError(), e)
        }
    }

    private suspend fun doExtract(
        uri: Uri,
        destDir: File,
        zipSizeBytes: Long,
        onProgress: (fraction: Float?, detail: String) -> Unit
    ): Result {
        if (!destDir.isDirectory && !destDir.mkdirs()) {
            throw ImportException(ImportErrors.storage("could not create the destination folder"))
        }
        val root = destDir.canonicalFile
        val rootPrefix = root.path + File.separator

        var entryTotal = 0
        var files = 0
        var totalBytes = 0L
        val buffer = ByteArray(32 * 1024)

        withZipStream(context, uri) { zip, counting ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val entry = zip.nextEntry ?: break
                entryTotal++
                if (entryTotal > ZipLimits.MAX_ENTRIES) throw ImportException(ImportErrors.tooManyEntries())

                when (val check = ZipEntryPaths.check(entry.name)) {
                    is ZipEntryPaths.Result.Ignored -> Unit
                    is ZipEntryPaths.Result.Unsafe ->
                        throw ImportException(ImportErrors.unsafeEntry(entry.name, check.reason))
                    is ZipEntryPaths.Result.Ok -> {
                        val target = File(root, check.path).canonicalFile
                        if (!target.path.startsWith(rootPrefix)) {
                            throw ImportException(
                                ImportErrors.unsafeEntry(entry.name, "it would be written outside the project folder")
                            )
                        }

                        if (ZipEntryPaths.isDirectory(entry)) {
                            if (target.exists() && !target.isDirectory) {
                                throw ImportException(ImportErrors.duplicateEntry(entry.name))
                            }
                            if (!target.isDirectory && !target.mkdirs()) {
                                throw ImportException(ImportErrors.storage("could not create a folder"))
                            }
                        } else {
                            if (target.exists()) throw ImportException(ImportErrors.duplicateEntry(entry.name))
                            val parent = target.parentFile
                                ?: throw ImportException(ImportErrors.unsafeEntry(entry.name, "invalid location"))
                            if (parent.exists() && !parent.isDirectory) {
                                throw ImportException(ImportErrors.duplicateEntry(entry.name))
                            }
                            if (!parent.isDirectory && !parent.mkdirs()) {
                                throw ImportException(ImportErrors.storage("could not create a folder"))
                            }

                            var entryBytes = 0L
                            FileOutputStream(target).use { out ->
                                while (true) {
                                    currentCoroutineContext().ensureActive()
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
                                    out.write(buffer, 0, n)
                                    onProgress(
                                        if (zipSizeBytes > 0) {
                                            (consumed.toFloat() / zipSizeBytes).coerceIn(0f, 1f)
                                        } else {
                                            null
                                        },
                                        "$files files extracted"
                                    )
                                }
                            }
                            files++
                        }
                    }
                }
            }
        }
        return Result(files, totalBytes)
    }
}
