package com.aiappbuilder.mobile.data.ai

import com.aiappbuilder.mobile.domain.model.GeneratedProject
import com.aiappbuilder.mobile.domain.model.GenerationRequest
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * Talks to the Gemini Developer API (REST, HTTPS) with the API key in the "x-goog-api-key" header, so the key never
 * appears in a URL. Handles timeouts, network failures, HTTP / quota errors and invalid answers. Cancelling the
 * calling coroutine aborts the request. Error messages never contain the key.
 */
class GeminiClient(
    private val transport: HttpTransport,
    private val baseUrl: String = GeminiConfig.BASE_URL
) {

    /** Real request that doubles as API key validation: lists the models the key can use. */
    suspend fun listModels(apiKey: String): List<GeminiModelInfo> {
        requireUsableKey(apiKey)
        val response = send(apiKey) {
            transport.get("$baseUrl/models?pageSize=1000", headers(apiKey), GeminiConfig.LIST_READ_TIMEOUT_MS)
        }
        return GeminiResponseParser.parseModels(response.body)
    }

    suspend fun generateProject(apiKey: String, model: String, request: GenerationRequest): GeneratedProject {
        requireUsableKey(apiKey)
        if (!GeminiConfig.MODEL_ID_REGEX.matches(model)) {
            throw GeminiException(GeminiErrorKind.BAD_REQUEST, "\"${model.take(40)}\" is not a valid model ID.")
        }
        val url = "$baseUrl/models/$model:generateContent"

        val thinking = supportsThinkingLevel(model)
        val response: HttpResponse = try {
            postGenerate(url, apiKey, request, thinking)
        } catch (e: GeminiException) {
            // Some models reject thinkingConfig: retry once without it.
            if (thinking && e.kind == GeminiErrorKind.BAD_REQUEST &&
                e.message.orEmpty().contains("thinking", ignoreCase = true)
            ) {
                postGenerate(url, apiKey, request, false)
            } else {
                throw e
            }
        }
        return GeminiResponseParser.parseGenerateResponse(response.body)
    }

    /**
     * Generic text/JSON generation (used for code edits and repairs). Retries transient failures (timeout, network,
     * server errors) up to [retries] times with a growing pause; quota and key errors are NOT retried.
     */
    suspend fun generateJson(
        apiKey: String,
        model: String,
        system: String,
        user: String,
        retries: Int = 2,
        pause: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) }
    ): String {
        requireUsableKey(apiKey)
        if (!GeminiConfig.MODEL_ID_REGEX.matches(model)) {
            throw GeminiException(GeminiErrorKind.BAD_REQUEST, "\"${model.take(40)}\" is not a valid model ID.")
        }
        val url = "$baseUrl/models/$model:generateContent"
        var attempt = 0
        while (true) {
            try {
                val body = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
                    .put("contents", JSONArray().put(JSONObject().put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", user)))))
                    .put("generationConfig", JSONObject().put("responseMimeType", "application/json")
                        .put("temperature", 0.2).put("maxOutputTokens", GeminiConfig.MAX_OUTPUT_TOKENS))
                    .toString()
                val response = send(apiKey) { transport.postJson(url, headers(apiKey), body, GeminiConfig.GENERATE_READ_TIMEOUT_MS) }
                return GeminiResponseParser.extractText(response.body)
            } catch (e: GeminiException) {
                val transient = e.kind == GeminiErrorKind.TIMEOUT || e.kind == GeminiErrorKind.NETWORK || e.kind == GeminiErrorKind.SERVER_ERROR
                if (!transient || attempt >= retries) throw e
                attempt++
                pause(1500L * attempt)
            }
        }
    }

    // ---- internals -----------------------------------------------------------------------------------------

    private suspend fun postGenerate(
        url: String,
        apiKey: String,
        request: GenerationRequest,
        includeThinking: Boolean
    ): HttpResponse {
        val body = buildRequestBody(request, includeThinking)
        return send(apiKey) {
            transport.postJson(url, headers(apiKey), body, GeminiConfig.GENERATE_READ_TIMEOUT_MS)
        }
    }

    private suspend fun send(apiKey: String, call: suspend () -> HttpResponse): HttpResponse {
        val response = try {
            call()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw GeminiException(
                GeminiErrorKind.TIMEOUT,
                "The request timed out. Check your connection and try again.",
                retryable = true,
                cause = e
            )
        } catch (e: IOException) {
            throw GeminiException(
                GeminiErrorKind.NETWORK,
                "Could not reach the Gemini API. Check your internet connection and try again.",
                retryable = true,
                cause = e
            )
        }
        if (response.code !in 200..299) throw mapHttpError(response.code, response.body, apiKey)
        return response
    }

    internal fun mapHttpError(code: Int, body: String, apiKey: String): GeminiException {
        val parsed = GeminiResponseParser.parseApiError(body)
        val detail = sanitize(parsed?.first, apiKey)
        val status = parsed?.second.orEmpty()
        val keyRejected = body.contains("API_KEY_INVALID") || body.contains("API key not valid", ignoreCase = true)
        val suffix = if (detail.isNotEmpty()) " ($detail)" else ""

        return when {
            code == 401 || keyRejected ->
                GeminiException(
                    GeminiErrorKind.INVALID_API_KEY,
                    "Google rejected the API key. Check that it is correct and still active.",
                    httpCode = code
                )
            code == 403 ->
                GeminiException(
                    GeminiErrorKind.PERMISSION_DENIED,
                    "This API key is not allowed to use the Gemini API or this model " +
                        "(key restrictions, region or API access).$suffix",
                    httpCode = code
                )
            code == 404 ->
                GeminiException(
                    GeminiErrorKind.MODEL_NOT_FOUND,
                    "The selected model was not found. Choose another model in Settings.$suffix",
                    httpCode = code
                )
            code == 429 || status == "RESOURCE_EXHAUSTED" ->
                GeminiException(
                    GeminiErrorKind.QUOTA_EXCEEDED,
                    "The Gemini API quota or rate limit was reached. Wait a few minutes, or check your plan " +
                        "and billing in Google AI Studio.",
                    retryable = true,
                    httpCode = code
                )
            code == 400 ->
                GeminiException(
                    GeminiErrorKind.BAD_REQUEST,
                    "The request was rejected by the Gemini API.$suffix",
                    httpCode = code
                )
            code == 408 || code == 500 || code == 502 || code == 503 || code == 504 ->
                GeminiException(
                    GeminiErrorKind.SERVER_ERROR,
                    "The Gemini service is temporarily unavailable or overloaded (HTTP $code). Try again shortly.",
                    retryable = true,
                    httpCode = code
                )
            else ->
                GeminiException(
                    GeminiErrorKind.UNKNOWN,
                    "Unexpected answer from the Gemini API (HTTP $code).$suffix",
                    httpCode = code
                )
        }
    }

    private fun buildRequestBody(request: GenerationRequest, includeThinking: Boolean): String {
        val generationConfig = JSONObject()
            .put("responseMimeType", "application/json")
            .put("responseSchema", GeminiPrompt.responseSchema())
            .put("temperature", 0.4)
            .put("maxOutputTokens", GeminiConfig.MAX_OUTPUT_TOKENS)
        if (includeThinking) {
            // Leaves most of the output budget for the project itself.
            generationConfig.put("thinkingConfig", JSONObject().put("thinkingLevel", "LOW"))
        }
        return JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", GeminiPrompt.systemInstruction(request))))
            )
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", GeminiPrompt.userPrompt(request))))
                )
            )
            .put("generationConfig", generationConfig)
            .toString()
    }

    private fun supportsThinkingLevel(model: String): Boolean =
        model.startsWith("gemini-3") || model.startsWith("gemini-4")

    private fun headers(apiKey: String): Map<String, String> = mapOf(
        "x-goog-api-key" to apiKey,
        "Content-Type" to "application/json; charset=utf-8",
        "Accept" to "application/json"
    )

    private fun requireUsableKey(apiKey: String) {
        if (apiKey.isBlank() || apiKey.any { it.isISOControl() || it.isWhitespace() }) {
            throw GeminiException(GeminiErrorKind.NO_API_KEY, "Add a valid Gemini API key in Settings.")
        }
    }

    /** Removes the key and anything that looks like a Google API key from text shown to the user. */
    private fun sanitize(text: String?, apiKey: String): String {
        if (text.isNullOrBlank()) return ""
        var cleaned = text.replace(apiKey, "[hidden]")
        cleaned = KEY_PATTERN.replace(cleaned, "[hidden]")
        cleaned = cleaned.replace('\n', ' ').replace('\r', ' ').trim()
        return cleaned.take(200)
    }

    private companion object {
        val KEY_PATTERN = Regex("AIza[0-9A-Za-z_\\-]{20,}")
    }
}
