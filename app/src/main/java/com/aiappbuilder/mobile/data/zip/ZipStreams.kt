package com.aiappbuilder.mobile.data.zip

import android.content.Context
import android.net.Uri
import com.aiappbuilder.mobile.domain.model.ImportException
import com.aiappbuilder.mobile.domain.model.ZipLimits
import java.io.BufferedInputStream
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Counts the (compressed) bytes read from the underlying stream; used for progress and ratio checks. */
internal class CountingInputStream(input: InputStream) : FilterInputStream(input) {
    @Volatile
    var count: Long = 0L
        private set

    override fun read(): Int {
        val value = super.read()
        if (value >= 0) count++
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val n = super.read(b, off, len)
        if (n > 0) count += n
        return n
    }

    override fun skip(n: Long): Long {
        val skipped = super.skip(n)
        if (skipped > 0) count += skipped
        return skipped
    }
}

internal const val STREAM_BUFFER_BYTES = 64 * 1024

internal fun openRawStream(context: Context, uri: Uri): InputStream {
    val stream = try {
        context.contentResolver.openInputStream(uri)
    } catch (e: FileNotFoundException) {
        null
    } catch (e: SecurityException) {
        null
    }
    return stream ?: throw ImportException(ImportErrors.cannotOpen())
}

/** Verifies the local-file-header (or empty-archive) signature "PK\u0003\u0004" / "PK\u0005\u0006". */
internal fun requireZipSignature(stream: BufferedInputStream) {
    stream.mark(16)
    val head = ByteArray(4)
    var read = 0
    while (read < head.size) {
        val n = stream.read(head, read, head.size - read)
        if (n < 0) break
        read += n
    }
    stream.reset()
    if (read == 0) throw ImportException(ImportErrors.empty())
    val isZip = read == 4 &&
        head[0] == 0x50.toByte() && head[1] == 0x4B.toByte() &&
        ((head[2] == 0x03.toByte() && head[3] == 0x04.toByte()) ||
            (head[2] == 0x05.toByte() && head[3] == 0x06.toByte()))
    if (!isZip) throw ImportException(ImportErrors.notAZip())
}

/**
 * Opens the picked document as a streaming [ZipInputStream] (no temporary copy, no random access needed)
 * and always closes it. Runs [block] with the ZIP stream and a counter of the compressed bytes consumed.
 */
internal inline fun <T> withZipStream(
    context: Context,
    uri: Uri,
    block: (ZipInputStream, CountingInputStream) -> T
): T {
    val raw = openRawStream(context, uri)
    try {
        val counting = CountingInputStream(raw)
        val buffered = BufferedInputStream(counting, STREAM_BUFFER_BYTES)
        requireZipSignature(buffered)
        val zip = ZipInputStream(buffered, Charsets.UTF_8)
        return block(zip, counting)
    } finally {
        try {
            raw.close()
        } catch (e: IOException) {
            // Nothing useful can be done if closing a read-only stream fails.
        }
    }
}

/**
 * Validation of ZIP entry names. Used by BOTH the inspection pass and the extraction pass.
 * Rejects absolute paths, drive letters, "..", control characters and over-long / too deep paths.
 */
internal object ZipEntryPaths {

    sealed interface Result {
        /** Safe, normalized relative path using "/" separators and no trailing slash. */
        data class Ok(val path: String) : Result

        /** OS metadata that is silently skipped (__MACOSX, .DS_Store, ...). */
        data object Ignored : Result

        data class Unsafe(val reason: String) : Result
    }

    private val DRIVE_LETTER = Regex("^[A-Za-z]:")
    private val IGNORED_FILE_NAMES = setOf(".DS_Store", "Thumbs.db", "desktop.ini")

    fun check(rawName: String): Result {
        if (rawName.isEmpty()) return Result.Unsafe("empty name")
        if (rawName.length > ZipLimits.MAX_PATH_LENGTH) return Result.Unsafe("path is too long")
        if (rawName.any { it.code < 0x20 || it.code == 0x7F }) return Result.Unsafe("contains control characters")

        val normalized = rawName.replace('\\', '/')
        if (normalized.startsWith("/")) return Result.Unsafe("absolute path")
        if (DRIVE_LETTER.containsMatchIn(normalized)) return Result.Unsafe("drive letter path")

        val segments = ArrayList<String>()
        for (segment in normalized.split('/')) {
            if (segment == "..") return Result.Unsafe("parent folder reference (..)")
            if (segment.isEmpty() || segment == ".") continue
            if (segment.length > ZipLimits.MAX_SEGMENT_LENGTH) return Result.Unsafe("file name is too long")
            segments.add(segment)
        }
        if (segments.isEmpty()) return Result.Ignored
        if (segments.size > ZipLimits.MAX_PATH_DEPTH) return Result.Unsafe("path is nested too deeply")
        if (segments[0] == "__MACOSX" || segments.last() in IGNORED_FILE_NAMES) return Result.Ignored
        return Result.Ok(segments.joinToString("/"))
    }

    /** True for directory entries, including Windows-style names ending in a backslash. */
    fun isDirectory(entry: java.util.zip.ZipEntry): Boolean =
        entry.isDirectory || entry.name.endsWith("\\")
}
