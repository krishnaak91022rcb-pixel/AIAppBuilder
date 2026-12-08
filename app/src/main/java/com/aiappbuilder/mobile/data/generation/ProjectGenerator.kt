package com.aiappbuilder.mobile.data.generation

import com.aiappbuilder.mobile.data.ai.GeminiException
import com.aiappbuilder.mobile.data.ai.ProjectCodeGenerator
import com.aiappbuilder.mobile.data.history.GenerationHistoryRepository
import com.aiappbuilder.mobile.data.repository.ProjectRepository
import com.aiappbuilder.mobile.data.storage.ProjectStorage
import com.aiappbuilder.mobile.data.zip.ProjectAnalyzer
import com.aiappbuilder.mobile.domain.model.AppProject
import com.aiappbuilder.mobile.domain.model.GenerationException
import com.aiappbuilder.mobile.domain.model.GenerationProgress
import com.aiappbuilder.mobile.domain.model.GenerationRecord
import com.aiappbuilder.mobile.domain.model.GenerationRequest
import com.aiappbuilder.mobile.domain.model.GenerationStage
import com.aiappbuilder.mobile.domain.model.GenerationStatus
import com.aiappbuilder.mobile.domain.model.ImportException
import com.aiappbuilder.mobile.domain.model.ProjectSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Whole "Create New App" pipeline:
 * request check -> Gemini -> validation of every file -> write to a staging folder -> analysis of the written
 * project -> atomic publish as a NEW project (fresh UUID, so no existing project is ever touched) -> history record.
 * A failure or cancellation at any step leaves no project and no staging files behind.
 */
class ProjectGenerator(
    private val ai: ProjectCodeGenerator,
    private val storage: ProjectStorage,
    private val projects: ProjectRepository,
    private val history: GenerationHistoryRepository,
    private val modelName: () -> String? = { null },
    private val validator: GeneratedFileValidator = GeneratedFileValidator(),
    private val writer: ProjectWriter = ProjectWriter(),
    private val analyzer: ProjectAnalyzer = ProjectAnalyzer(),
    private val clock: () -> Long = System::currentTimeMillis
) {

    /**
     * @throws GenerationException with a user-facing error for every expected failure
     * @throws CancellationException when the calling coroutine is cancelled
     */
    suspend fun generate(
        request: GenerationRequest,
        onProgress: (GenerationProgress) -> Unit = {}
    ): AppProject {
        var status = GenerationStatus.FAILED
        var projectId: String? = null
        var errorText: String? = null
        try {
            request.validationError()?.let { throw GenerationException(GenerationErrors.invalidRequest(it)) }

            onProgress(GenerationProgress(GenerationStage.PREPARING))
            onProgress(GenerationProgress(GenerationStage.GENERATING, modelName()))
            val generated = try {
                ai.generateProject(request)
            } catch (e: GeminiException) {
                throw GenerationException(GenerationErrors.fromGemini(e), e)
            }

            onProgress(GenerationProgress(GenerationStage.VALIDATING))
            val files = validator.validate(generated, request)

            val id = storage.newId()
            val staging = storage.stagingDir(id)
            try {
                onProgress(GenerationProgress(GenerationStage.WRITING, "${files.size} files"))
                val extractDir = File(staging, "extract")
                val written = withContext(Dispatchers.IO) {
                    if (!extractDir.mkdirs()) throw IOException("Cannot create a temporary folder")
                    writer.write(files, extractDir)
                }

                onProgress(GenerationProgress(GenerationStage.ANALYZING))
                val analysis = try {
                    analyzer.analyze(extractDir, request.appName.trim(), written.totalBytes)
                } catch (e: ImportException) {
                    throw GenerationException(
                        GenerationErrors.invalidProject(
                            "The generated project is not a valid Android project: ${e.error.title}. Nothing was saved."
                        ),
                        e
                    )
                }

                val extraWarnings = ArrayList<String>()
                val applicationId = analysis.details.applicationId
                if (applicationId == null) {
                    extraWarnings += "No applicationId could be detected in the generated Gradle files."
                } else if (!APPLICATION_ID_REGEX.matches(applicationId)) {
                    throw GenerationException(
                        GenerationErrors.invalidProject("The generated applicationId is not valid. Nothing was saved.")
                    )
                } else if (applicationId != request.packageName) {
                    extraWarnings += "The applicationId is \"$applicationId\" instead of the requested \"${request.packageName}\"."
                }

                val project = AppProject(
                    id = id,
                    name = request.appName.trim(),
                    source = ProjectSource.AI_GENERATED,
                    createdAtMillis = clock(),
                    details = analysis.details.copy(
                        originalZipName = request.appName.trim(),
                        warnings = analysis.details.warnings + extraWarnings
                    )
                )
                val saved = withContext(Dispatchers.IO) {
                    storage.publishFromStaging(id, staging, analysis.projectRoot, project)
                }
                projects.reload()

                status = GenerationStatus.SUCCESS
                projectId = id
                return saved
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { staging.deleteRecursively() }
            }
        } catch (e: CancellationException) {
            status = GenerationStatus.CANCELLED
            throw e
        } catch (e: GenerationException) {
            errorText = e.error.message
            throw e
        } catch (e: IOException) {
            val error = GenerationErrors.storage(null)
            errorText = error.message
            throw GenerationException(error, e)
        } catch (e: Exception) {
            val error = GenerationErrors.unknown(null)
            errorText = error.message
            throw GenerationException(error, e)
        } finally {
            val record = GenerationRecord(
                id = UUID.randomUUID().toString(),
                createdAtMillis = clock(),
                appName = request.appName.trim().take(GenerationRequest.MAX_NAME),
                prompt = request.description.trim().take(GenerationRequest.MAX_DESCRIPTION),
                language = request.language,
                uiFramework = request.uiFramework,
                minSdk = request.minSdk,
                status = status,
                projectId = projectId,
                model = modelName(),
                errorMessage = errorText?.take(500)
            )
            withContext(NonCancellable) {
                try {
                    history.add(record)
                } catch (e: Exception) {
                    // History is best effort: a failing history write must not hide the real result.
                }
            }
        }
    }

    private companion object {
        val APPLICATION_ID_REGEX = Regex("[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+")
    }
}
