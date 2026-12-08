package com.aiappbuilder.mobile

import com.aiappbuilder.mobile.data.ai.GeminiClient
import com.aiappbuilder.mobile.data.ai.GeminiErrorKind
import com.aiappbuilder.mobile.data.ai.GeminiException
import com.aiappbuilder.mobile.data.ai.HttpResponse
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class GeminiClientTest {

    private fun newClient(handler: suspend (RecordedRequest) -> HttpResponse): Pair<GeminiClient, FakeTransport> {
        val transport = FakeTransport(handler)
        return GeminiClient(transport) to transport
    }

    private suspend fun errorFor(code: Int, body: String): GeminiException {
        val (client, _) = newClient { HttpResponse(code, body) }
        return assertFailsSuspend { client.listModels(TEST_KEY) }
    }

    private suspend inline fun assertFailsSuspend(crossinline block: suspend () -> Unit): GeminiException {
        try {
            block()
        } catch (e: GeminiException) {
            return e
        }
        throw AssertionError("Expected GeminiException")
    }

    @Test
    fun listModelsSendsKeyInHeaderOnlyAndUsesHttps() = runTest {
        val (client, transport) = newClient { HttpResponse(200, TestData.modelsResponse("gemini-3.8-flash")) }
        val models = client.listModels(TEST_KEY)
        assertEquals(1, models.size)
        val request = transport.requests.single()
        assertTrue(request.url.startsWith("https://"))
        assertFalse("key must not be in the URL", request.url.contains(TEST_KEY))
        assertEquals(TEST_KEY, request.headers["x-goog-api-key"])
    }

    @Test
    fun invalidKeyBadRequestMapsToInvalidApiKey() = runTest {
        val e = errorFor(400, TestData.apiError(400, "API key not valid. Please pass a valid API key.", "INVALID_ARGUMENT"))
        assertEquals(GeminiErrorKind.INVALID_API_KEY, e.kind)
    }

    @Test
    fun http401MapsToInvalidApiKey() = runTest {
        assertEquals(GeminiErrorKind.INVALID_API_KEY, errorFor(401, "{}").kind)
    }

    @Test
    fun http403MapsToPermissionDenied() = runTest {
        assertEquals(GeminiErrorKind.PERMISSION_DENIED, errorFor(403, TestData.apiError(403, "denied", "PERMISSION_DENIED")).kind)
    }

    @Test
    fun http404MapsToModelNotFound() = runTest {
        assertEquals(GeminiErrorKind.MODEL_NOT_FOUND, errorFor(404, TestData.apiError(404, "gone", "NOT_FOUND")).kind)
    }

    @Test
    fun http429MapsToRetryableQuotaError() = runTest {
        val e = errorFor(429, TestData.apiError(429, "Quota exceeded", "RESOURCE_EXHAUSTED"))
        assertEquals(GeminiErrorKind.QUOTA_EXCEEDED, e.kind)
        assertTrue(e.retryable)
    }

    @Test
    fun serverErrorsAreRetryable() = runTest {
        for (code in listOf(500, 502, 503, 504)) {
            val e = errorFor(code, "")
            assertEquals(GeminiErrorKind.SERVER_ERROR, e.kind)
            assertTrue(e.retryable)
        }
    }

    @Test
    fun timeoutMapsToTimeout() = runTest {
        val (client, _) = newClient { throw SocketTimeoutException("slow") }
        val e = assertFailsSuspend { client.listModels(TEST_KEY) }
        assertEquals(GeminiErrorKind.TIMEOUT, e.kind)
        assertTrue(e.retryable)
    }

    @Test
    fun networkFailuresMapToNetwork() = runTest {
        for (failure in listOf<IOException>(UnknownHostException("host"), IOException("reset"))) {
            val (client, _) = newClient { throw failure }
            val e = assertFailsSuspend { client.listModels(TEST_KEY) }
            assertEquals(GeminiErrorKind.NETWORK, e.kind)
        }
    }

    @Test
    fun errorMessagesNeverContainTheApiKey() = runTest {
        val body = TestData.apiError(403, "The key $TEST_KEY is restricted", "PERMISSION_DENIED")
        val e = errorFor(403, body)
        assertFalse(e.message.orEmpty().contains(TEST_KEY))
        assertFalse(e.message.orEmpty().contains("AIza"))
    }

    @Test
    fun blankKeyFailsWithoutNetworkCall() = runTest {
        val (client, transport) = newClient { HttpResponse(200, "{}") }
        val e = assertFailsSuspend { client.listModels("  ") }
        assertEquals(GeminiErrorKind.NO_API_KEY, e.kind)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun generateProjectBuildsStructuredRequestAndParsesAnswer() = runTest {
        val (client, transport) = newClient { HttpResponse(200, TestData.generateResponse(TestData.projectJson())) }
        val project = client.generateProject(TEST_KEY, "gemini-3.8-flash", TestData.request())
        assertEquals(TestData.validFiles().size, project.files.size)

        val request = transport.requests.single()
        assertTrue(request.url.endsWith("/models/gemini-3.8-flash:generateContent"))
        assertFalse(request.url.contains(TEST_KEY))
        val body = JSONObject(request.body.orEmpty())
        assertFalse("key must not be in the body", request.body.orEmpty().contains(TEST_KEY))
        val config = body.getJSONObject("generationConfig")
        assertEquals("application/json", config.getString("responseMimeType"))
        assertTrue(config.has("responseSchema"))
        assertTrue(config.getJSONObject("thinkingConfig").has("thinkingLevel"))
        assertTrue(body.has("systemInstruction"))
        assertTrue(request.body.orEmpty().contains("com.example.todo"))
    }

    @Test
    fun retriesOnceWithoutThinkingConfigWhenModelRejectsIt() = runTest {
        var calls = 0
        val (client, transport) = newClient {
            calls++
            if (calls == 1) {
                HttpResponse(400, TestData.apiError(400, "Thinking level is not supported", "INVALID_ARGUMENT"))
            } else {
                HttpResponse(200, TestData.generateResponse(TestData.projectJson()))
            }
        }
        client.generateProject(TEST_KEY, "gemini-3.8-flash", TestData.request())
        assertEquals(2, transport.requests.size)
        val second = JSONObject(transport.requests[1].body.orEmpty()).getJSONObject("generationConfig")
        assertFalse(second.has("thinkingConfig"))
    }

    @Test
    fun invalidModelIdIsRejectedLocally() = runTest {
        val (client, transport) = newClient { HttpResponse(200, "{}") }
        val e = assertFailsSuspend { client.generateProject(TEST_KEY, "bad model/../x", TestData.request()) }
        assertEquals(GeminiErrorKind.BAD_REQUEST, e.kind)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun malformedSuccessBodyIsInvalidResponse() = runTest {
        val (client, _) = newClient { HttpResponse(200, "<html>proxy login</html>") }
        val e = assertFailsSuspend { client.generateProject(TEST_KEY, "gemini-3.8-flash", TestData.request()) }
        assertEquals(GeminiErrorKind.INVALID_RESPONSE, e.kind)
    }

    @Test
    fun cancellationAbortsTheRequest() = runTest {
        var started = false
        val (client, _) = newClient {
            started = true
            awaitCancellation()
        }
        val job = launch { client.listModels(TEST_KEY) }
        runCurrent()
        assertTrue(started)
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
    }
}
