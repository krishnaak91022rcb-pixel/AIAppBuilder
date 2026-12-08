package com.aiappbuilder.mobile.data.generation

import com.aiappbuilder.mobile.domain.model.GeneratedFile
import com.aiappbuilder.mobile.domain.model.GenerationError
import com.aiappbuilder.mobile.domain.model.GenerationErrorKind
import com.aiappbuilder.mobile.domain.model.GenerationException
import java.io.File
import java.io.IOException

/**
 * Writes already validated files into an EMPTY target directory. As defence in depth it re-checks every path,
 * refuses to leave the target directory (canonical path check) and never overwrites an existing file.
 * Nothing is executed: files are written as plain text.
 */
class ProjectWriter(private val validator: GeneratedFileValidator = GeneratedFileValidator()) {

    data class WriteResult(val fileCount: Int, val totalBytes: Long)

    /** @throws GenerationException for unsafe paths, @throws IOException for storage problems. */
    fun write(files: List<GeneratedFile>, targetDir: File): WriteResult {
        if (!targetDir.isDirectory && !targetDir.mkdirs()) throw IOException("Cannot create the project folder")
        val root = targetDir.canonicalFile
        val rootPrefix = root.path + File.separator

        var total = 0L
        for (file in files) {
            val problem = validator.validatePath(file.path)
            if (problem != null) throw unsafe(file.path, problem)

            val target = File(root, file.path).canonicalFile
            if (!target.path.startsWith(rootPrefix)) throw unsafe(file.path, "it would be written outside the project folder")
            if (target.exists()) throw unsafe(file.path, "the file already exists")

            val parent = target.parentFile ?: throw unsafe(file.path, "invalid location")
            if (parent.exists() && !parent.isDirectory) throw unsafe(file.path, "a file with the folder's name exists")
            if (!parent.isDirectory && !parent.mkdirs()) throw IOException("Cannot create a folder")

            val bytes = file.content.toByteArray(Charsets.UTF_8)
            target.outputStream().use { it.write(bytes) }
            total += bytes.size
        }
        return WriteResult(files.size, total)
    }

    private fun unsafe(path: String, reason: String): GenerationException = GenerationException(
        GenerationError(
            kind = GenerationErrorKind.INVALID_PROJECT,
            title = "Unsafe file path rejected",
            message = "The file \"${path.take(80).map { if (it.isISOControl()) '?' else it }.joinToString("")}\" " +
                "was rejected ($reason). Nothing was saved.",
            retryable = true
        )
    )
}
