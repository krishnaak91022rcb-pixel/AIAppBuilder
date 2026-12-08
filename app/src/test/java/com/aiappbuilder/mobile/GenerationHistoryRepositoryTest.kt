package com.aiappbuilder.mobile

import com.aiappbuilder.mobile.data.history.GenerationHistoryRepository
import com.aiappbuilder.mobile.domain.model.CodeLanguage
import com.aiappbuilder.mobile.domain.model.GenerationRecord
import com.aiappbuilder.mobile.domain.model.GenerationStatus
import com.aiappbuilder.mobile.domain.model.UiFramework
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class GenerationHistoryRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val file get() = File(tmp.root, "history/generations.json")

    private fun record(id: String, status: GenerationStatus = GenerationStatus.SUCCESS, projectId: String? = "p-$id") =
        GenerationRecord(
            id = id,
            createdAtMillis = 1000L,
            appName = "App $id",
            prompt = "Prompt for $id",
            language = CodeLanguage.JAVA,
            uiFramework = UiFramework.XML_VIEWS,
            minSdk = 28,
            status = status,
            projectId = projectId,
            model = "m",
            errorMessage = if (status == GenerationStatus.FAILED) "boom" else null
        )

    @Test
    fun startsEmpty() = runTest {
        assertTrue(GenerationHistoryRepository(file).observe().first().isEmpty())
    }

    @Test
    fun addsNewestFirstAndPersistsAllFields() = runTest {
        val repo = GenerationHistoryRepository(file)
        repo.add(record("1"))
        repo.add(record("2", GenerationStatus.FAILED, projectId = null))

        val reopened = GenerationHistoryRepository(file).observe().first()
        assertEquals(listOf("2", "1"), reopened.map { it.id })
        val failed = reopened.first()
        assertEquals(GenerationStatus.FAILED, failed.status)
        assertNull(failed.projectId)
        assertEquals("boom", failed.errorMessage)
        assertEquals(CodeLanguage.JAVA, failed.language)
        assertEquals(UiFramework.XML_VIEWS, failed.uiFramework)
        assertEquals(28, failed.minSdk)
        assertEquals("Prompt for 2", failed.prompt)
    }

    @Test
    fun capsTheNumberOfRecords() = runTest {
        val repo = GenerationHistoryRepository(file, maxRecords = 3)
        (1..5).forEach { repo.add(record(it.toString())) }
        assertEquals(listOf("5", "4", "3"), repo.observe().first().map { it.id })
    }

    @Test
    fun deleteAndClearWork() = runTest {
        val repo = GenerationHistoryRepository(file)
        repo.add(record("1"))
        repo.add(record("2"))
        repo.delete("1")
        assertEquals(listOf("2"), repo.observe().first().map { it.id })
        repo.clear()
        assertTrue(repo.observe().first().isEmpty())
        assertTrue(GenerationHistoryRepository(file).observe().first().isEmpty())
    }

    @Test
    fun corruptFileIsTreatedAsEmptyAndRecovers() = runTest {
        file.parentFile!!.mkdirs()
        file.writeText("{ this is not json")
        val repo = GenerationHistoryRepository(file)
        assertTrue(repo.observe().first().isEmpty())
        repo.add(record("1"))
        assertEquals(1, GenerationHistoryRepository(file).observe().first().size)
    }

    @Test
    fun fileNeverContainsApiKeys() = runTest {
        val repo = GenerationHistoryRepository(file)
        repo.add(record("1"))
        assertFalse(file.readText().contains("AIza"))
    }
}
