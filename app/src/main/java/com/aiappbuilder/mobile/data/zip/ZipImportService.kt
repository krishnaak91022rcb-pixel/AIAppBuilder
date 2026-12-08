package com.aiappbuilder.mobile.data.zip

import android.content.Context
import android.net.Uri
import com.aiappbuilder.mobile.data.repository.ProjectRepository
import com.aiappbuilder.mobile.data.storage.ProjectStorage
import com.aiappbuilder.mobile.domain.model.AppProject
import com.aiappbuilder.mobile.domain.model.ImportException
import com.aiappbuilder.mobile.domain.model.ImportProgress
import com.aiappbuilder.mobile.domain.model.ImportStage
import com.aiappbuilder.mobile.domain.model.ProjectSource
import com.aiappbuilder.mobile.domain.model.ZipFileInfo
import com.aiappbuilder.mobile.domain.model.ZipInspection
import com.aiappbuilder.mobile.domain.model.ZipLimits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Orchestrates the whole import:
 *  1. [readFileInfo] / [inspect]   - read-only validation (nothing is written),
 *  2. [importZip]                  - extract into a staging folder, analyze, then publish atomically.
 *
 * Failure or cancellation at any point removes the staging folder, so a failed import leaves no partial project.
 */
class ZipImportService(
    context: Context,
    private val storage: ProjectStorage,
    private val repository: ProjectRepository
) {
    private val inspector = ZipInspector(context)
    private val extractor = SafeZipExtractor(context)
    private val analyzer = ProjectAnalyzer()

    suspend fun readFileInfo(uri: Uri): ZipFileInfo = inspector.readFileInfo(uri)

    suspend fun inspect(file: ZipFileInfo, onProgress: (Float?) -> Unit): ZipInspection =
        inspector.inspect(Uri.parse(file.uriString), file.sizeBytes, onProgress)

    suspend fun importZip(
        file: ZipFileInfo,
        inspection: ZipInspection,
        onProgress: (ImportProgress) -> Unit
    ): AppProject {
        val uri = Uri.parse(file.uriString)
        val id = storage.newId()
        val staging = storage.stagingDir(id)
        try {
            val required = inspection.totalUncompressedBytes + ZipLimits.STORAGE_SAFETY_MARGIN_BYTES
            val available = storage.availableBytes()
            if (available < required) {
                throw ImportException(ImportErrors.insufficientStorage(required, available))
            }

            val extractDir = File(staging, "extract")
            if (!extractDir.mkdirs()) {
                throw ImportException(ImportErrors.storage("could not create a temporary folder"))
            }

            onProgress(ImportProgress(ImportStage.EXTRACTING, 0f, "Starting extraction"))
            var lastEmit = 0L
            extractor.extract(uri, extractDir, file.sizeBytes) { fraction, detail ->
                val now = System.currentTimeMillis()
                if (now - lastEmit >= 120) {
                    lastEmit = now
                    onProgress(ImportProgress(ImportStage.EXTRACTING, fraction, detail))
                }
            }

            onProgress(ImportProgress(ImportStage.ANALYZING, null, "Reading Gradle files and manifest"))
            val analysis = analyzer.analyze(extractDir, file.displayName, file.sizeBytes)

            onProgress(ImportProgress(ImportStage.SAVING, null, "Saving project"))
            val project = withContext(Dispatchers.IO) { finalizeProject(id, staging, analysis) }

            repository.reload()
            return project
        } catch (e: CancellationException) {
            throw e
        } catch (e: ImportException) {
            throw e
        } catch (e: Exception) {
            throw ImportException(e.toImportError(), e)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { staging.deleteRecursively() }
        }
    }

    /** Moves the detected project root into its final place and publishes it with one atomic rename. */
    private fun finalizeProject(id: String, staging: File, analysis: ProjectAnalyzer.Result): AppProject {
        val finalDir = File(staging, "final")
        if (!finalDir.mkdirs()) throw IOException("Cannot create the project folder")
        val sourceDir = File(finalDir, "source")
        if (!analysis.projectRoot.renameTo(sourceDir)) {
            if (!analysis.projectRoot.copyRecursively(sourceDir, overwrite = false)) {
                throw IOException("Cannot move the project files")
            }
        }

        val project = AppProject(
            id = id,
            name = analysis.name,
            source = ProjectSource.IMPORTED_ZIP,
            createdAtMillis = System.currentTimeMillis(),
            details = analysis.details
        )
        storage.writeMetadata(finalDir, project)
        storage.publish(id, finalDir)
        return project.copy(rootPath = storage.sourceDir(id).absolutePath)
    }
}
