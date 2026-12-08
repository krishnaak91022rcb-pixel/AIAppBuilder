package com.aiappbuilder.mobile

import com.aiappbuilder.mobile.data.ai.GeminiErrorKind
import com.aiappbuilder.mobile.data.ai.GeminiException
import com.aiappbuilder.mobile.data.ai.GeminiResponseParser
import com.aiappbuilder.mobile.domain.model.GeneratedFileType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiResponseParserTest {

    @Test
    fun parsesValidStructuredResponse() {
        val project = GeminiResponseParser.parseGenerateResponse(
            TestData.generateResponse(TestData.projectJson())
        )
        assertEquals("Todo", project.appName)
        assertEquals(TestData.validFiles().size, project.files.size)
        assertEquals(GeneratedFileType.KOTLIN, project.files.first { it.path.endsWith("MainActivity.kt") }.type)
        assertTrue(project.files.first { it.path == "settings.gradle.kts" }.content.contains("include"))
    }

    @Test
    fun acceptsJsonWrappedInMarkdownFence() {
        val fenced = "```json\n" + TestData.projectJson() + "\n```"
        val project = GeminiResponseParser.parseProjectJson(fenced)
        assertEquals(TestData.validFiles().size, project.files.size)
    }

    @Test
    fun ignoresThoughtParts() {
        val body = """{"candidates":[{"finishReason":"STOP","content":{"parts":[
            {"thought":true,"text":"thinking about it"},
            {"text":${org.json.JSONObject.quote(TestData.projectJson())}}]}}]}"""
        val project = GeminiResponseParser.parseGenerateResponse(body)
        assertEquals("Todo", project.appName)
    }

    @Test
    fun invalidJsonBodyIsInvalidResponse() {
        val e = assertFails<GeminiException> { GeminiResponseParser.parseGenerateResponse("not json {") }
        assertEquals(GeminiErrorKind.INVALID_RESPONSE, e.kind)
    }

    @Test
    fun invalidProjectJsonIsInvalidResponse() {
        val e = assertFails<GeminiException> {
            GeminiResponseParser.parseGenerateResponse(TestData.generateResponse("this is not json"))
        }
        assertEquals(GeminiErrorKind.INVALID_RESPONSE, e.kind)
        assertTrue(e.retryable)
    }

    @Test
    fun missingFilesListIsRejected() {
        val e = assertFails<GeminiException> { GeminiResponseParser.parseProjectJson("""{"appName":"x","notes":"y"}""") }
        assertEquals(GeminiErrorKind.INVALID_RESPONSE, e.kind)
    }

    @Test
    fun emptyFilesListIsRejected() {
        assertFails<GeminiException> { GeminiResponseParser.parseProjectJson("""{"appName":"x","notes":"y","files":[]}""") }
    }

    @Test
    fun fileWithoutContentIsRejected() {
        val json = """{"files":[{"path":"a.txt","type":"text"}]}"""
        val e = assertFails<GeminiException> { GeminiResponseParser.parseProjectJson(json) }
        assertTrue(e.message.orEmpty().contains("content"))
    }

    @Test
    fun unknownFileTypeIsRejected() {
        val json = """{"files":[{"path":"a.bin","type":"binary","content":"x"}]}"""
        assertFails<GeminiException> { GeminiResponseParser.parseProjectJson(json) }
    }

    @Test
    fun maxTokensFinishReasonIsTruncated() {
        val e = assertFails<GeminiException> {
            GeminiResponseParser.parseGenerateResponse(TestData.generateResponse("{}", "MAX_TOKENS"))
        }
        assertEquals(GeminiErrorKind.TRUNCATED, e.kind)
    }

    @Test
    fun safetyFinishReasonIsBlocked() {
        val e = assertFails<GeminiException> {
            GeminiResponseParser.parseGenerateResponse(TestData.generateResponse("{}", "SAFETY"))
        }
        assertEquals(GeminiErrorKind.BLOCKED, e.kind)
    }

    @Test
    fun promptFeedbackBlockReasonIsBlocked() {
        val body = """{"promptFeedback":{"blockReason":"SAFETY"}}"""
        val e = assertFails<GeminiException> { GeminiResponseParser.parseGenerateResponse(body) }
        assertEquals(GeminiErrorKind.BLOCKED, e.kind)
    }

    @Test
    fun noCandidatesIsInvalidResponse() {
        val e = assertFails<GeminiException> { GeminiResponseParser.parseGenerateResponse("""{"candidates":[]}""") }
        assertEquals(GeminiErrorKind.INVALID_RESPONSE, e.kind)
    }

    @Test
    fun parsesModelList() {
        val models = GeminiResponseParser.parseModels(TestData.modelsResponse("gemini-3.8-flash", "other"))
        assertEquals(listOf("gemini-3.8-flash", "other"), models.map { it.id })
        assertTrue(models.all { it.supportsGenerateContent })
    }

    @Test
    fun parsesApiErrorBody() {
        val parsed = GeminiResponseParser.parseApiError(TestData.apiError(429, "Quota", "RESOURCE_EXHAUSTED"))
        assertEquals("Quota", parsed?.first)
        assertEquals("RESOURCE_EXHAUSTED", parsed?.second)
        assertNull(GeminiResponseParser.parseApiError("<html>oops</html>"))
    }
}
