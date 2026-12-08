package com.aiappbuilder.mobile

import com.aiappbuilder.mobile.data.ai.GeminiErrorKind
import com.aiappbuilder.mobile.data.ai.GeminiException
import com.aiappbuilder.mobile.data.ai.ProjectCodeGenerator
import com.aiappbuilder.mobile.data.generation.ProjectGenerator
import com.aiappbuilder.mobile.data.history.GenerationHistoryRepository
import com.aiappbuilder.mobile.data.storage.ProjectStorage
import com.aiappbuilder.mobile.domain.model.GeneratedProject
import com.aiappbuilder.mobile.domain.model.GenerationErrorKind
import com.aiappbuilder.mobile.domain.model.GenerationException
import com.aiappbuilder.mobile.domain.model.GenerationRequest
import com.aiappbuilder.mobile.domain.model.GenerationStage
import com.aiappbuilder.mobile.domain.model.GenerationStatus
import com.aiappbuilder.mobile.domain.model.ProjectSource
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProjectGeneratorTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var storage: ProjectStorage
    private lateinit var history: GenerationHistoryRepository
    private val projects = FakeProjectRepository()

    @Before
    fun setUp() {
        storage = ProjectStorage(tmp.root)
        history = GenerationHistoryRepository(File(tmp.root, "history/generations.json"))
    }

    private fun generator(ai: ProjectCodeGenerator) =
        ProjectGenerator(ai, storage, projects, history, modelName = { "test-model" })

    private fun ai(project: () -> GeneratedProject) = object : ProjectCodeGenerator {
        override suspend fun generateProject(request: GenerationRequest): GeneratedProject = project()
    }

    private fun stagingLeftovers(): List<File> =
        File(tmp.root, "projects/.staging").listFiles()?.toList().orEmpty()

    @Test
    fun generatesValidatesAndStoresANewProject() = runTest {
        val stages = mutableListOf<GenerationStage>()
        val project = generator(ai { TestData.project() }).generate(TestData.request()) { stages += it.stage }

        assertEquals(ProjectSource.AI_GENERATED, project.source)
        assertEquals("Todo", project.name)
        assertEquals("com.example.todo", project.details?.applicationId)
        assertEquals(
            listOf(
                GenerationStage.PREPARING, GenerationStage.GENERATING, GenerationStage.VALIDATING,
                GenerationStage.WRITING, GenerationStage.ANALYZING
            ),
            stages
        )

        val stored = storage.loadAll()
        assertEquals(1, stored.size)
        assertEquals(project.id, stored.single().id)
        assertEquals(ProjectSource.AI_GENERATED, stored.single().source)
        assertTrue(File(storage.sourceDir(project.id), "app/src/main/java/com/example/todo/MainActivity.kt").isFile)
        assertTrue(stagingLeftovers().isEmpty())
        assertEquals(1, projects.reloads)

        val record = history.observe().first().single()
        assertEquals(GenerationStatus.SUCCESS, record.status)
        assertEquals(project.id, record.projectId)
        assertEquals("test-model", record.model)
        assertEquals("A simple to-do list app with categories and reminders", record.prompt)
    }

    @Test
    fun twoGenerationsCreateTwoSeparateProjects() = runTest {
        val gen = generator(ai { TestData.project() })
        val first = gen.generate(TestData.request())
        val second = gen.generate(TestData.request())
        assertNotEquals(first.id, second.id)
        assertEquals(2, storage.loadAll().size)
        assertTrue(File(storage.sourceDir(first.id), "settings.gradle.kts").isFile)
    }

    @Test
    fun aiErrorBecomesGenerationErrorAndSavesNothing() = runTest {
        val gen = generator(ai { throw GeminiException(GeminiErrorKind.QUOTA_EXCEEDED, "quota", retryable = true) })
        val e = assertFailsSuspend { gen.generate(TestData.request()) }
        assertEquals(GenerationErrorKind.QUOTA_EXCEEDED, e.error.kind)
        assertTrue(e.error.retryable)
        assertTrue(storage.loadAll().isEmpty())
        assertTrue(stagingLeftovers().isEmpty())
        assertEquals(GenerationStatus.FAILED, history.observe().first().single().status)
    }

    @Test
    fun invalidAiResponseIsReported() = runTest {
        val gen = generator(ai { throw GeminiException(GeminiErrorKind.INVALID_RESPONSE, "bad json", retryable = true) })
        val e = assertFailsSuspend { gen.generate(TestData.request()) }
        assertEquals(GenerationErrorKind.INVALID_RESPONSE, e.error.kind)
        assertTrue(storage.loadAll().isEmpty())
    }

    @Test
    fun unsafePathsAreRejectedBeforeAnythingIsWritten() = runTest {
        val gen = generator(ai { TestData.project(TestData.validFiles() + TestData.file("../evil.txt", "x")) })
        val e = assertFailsSuspend { gen.generate(TestData.request()) }
        assertEquals(GenerationErrorKind.INVALID_PROJECT, e.error.kind)
        assertTrue(storage.loadAll().isEmpty())
        assertTrue(tmp.root.walkTopDown().none { it.name == "evil.txt" })
        assertTrue(stagingLeftovers().isEmpty())
    }

    @Test
    fun incompleteProjectsAreRejected() = runTest {
        val gen = generator(ai { TestData.project(TestData.validFiles().filter { !it.path.endsWith("AndroidManifest.xml") }) })
        val e = assertFailsSuspend { gen.generate(TestData.request()) }
        assertEquals(GenerationErrorKind.INVALID_PROJECT, e.error.kind)
        assertTrue(storage.loadAll().isEmpty())
    }

    @Test
    fun storageFailureIsReportedAndLeavesNoProject() = runTest {
        // A plain file where the projects folder must be makes every folder creation fail.
        File(tmp.root, "projects").writeText("not a folder")
        val gen = generator(ai { TestData.project() })
        val e = assertFailsSuspend { gen.generate(TestData.request()) }
        assertEquals(GenerationErrorKind.STORAGE, e.error.kind)
        assertEquals(GenerationStatus.FAILED, history.observe().first().single().status)
    }

    @Test
    fun invalidRequestIsRejectedWithoutCallingTheAi() = runTest {
        var called = false
        val gen = generator(ai { called = true; TestData.project() })
        val e = assertFailsSuspend { gen.generate(TestData.request(description = "too short")) }
        assertEquals(GenerationErrorKind.INVALID_REQUEST, e.error.kind)
        assertFalse(called)
    }

    @Test
    fun cancellationStopsGenerationAndIsRecorded() = runTest {
        var started = false
        val gen = generator(object : ProjectCodeGenerator {
            override suspend fun generateProject(request: GenerationRequest): GeneratedProject {
                started = true
                awaitCancellation()
            }
        })
        val job = launch { gen.generate(TestData.request()) }
        runCurrent()
        assertTrue(started)
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertTrue(storage.loadAll().isEmpty())
        assertTrue(stagingLeftovers().isEmpty())
        assertEquals(GenerationStatus.CANCELLED, history.observe().first().single().status)
    }

    private suspend inline fun assertFailsSuspend(crossinline block: suspend () -> Unit): GenerationException {
        try {
            block()
        } catch (e: GenerationException) {
            return e
        }
        throw AssertionError("Expected GenerationException")
    }
}
