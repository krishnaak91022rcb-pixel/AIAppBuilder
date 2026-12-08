package com.aiappbuilder.mobile.data.ai

object GeminiConfig {
    const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"

    /** Default model. It can be changed in Settings because Google retires model IDs regularly. */
    const val DEFAULT_MODEL = "gemini-3.8-flash"

    const val CONNECT_TIMEOUT_MS = 15_000
    const val GENERATE_READ_TIMEOUT_MS = 240_000
    const val LIST_READ_TIMEOUT_MS = 20_000

    /** Includes thinking tokens on current models. */
    const val MAX_OUTPUT_TOKENS = 65_536
    const val MAX_RESPONSE_BYTES = 16 * 1024 * 1024

    val MODEL_ID_REGEX = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")
}

enum class GeminiErrorKind {
    NO_API_KEY,
    INVALID_API_KEY,
    PERMISSION_DENIED,
    QUOTA_EXCEEDED,
    MODEL_NOT_FOUND,
    BAD_REQUEST,
    SERVER_ERROR,
    TIMEOUT,
    NETWORK,
    BLOCKED,
    TRUNCATED,
    INVALID_RESPONSE,
    UNKNOWN
}

/** [message] is safe to show to the user: it never contains the API key. */
class GeminiException(
    val kind: GeminiErrorKind,
    message: String,
    val retryable: Boolean = false,
    val httpCode: Int? = null,
    cause: Throwable? = null
) : Exception(message, cause)

data class GeminiModelInfo(val id: String, val supportsGenerateContent: Boolean)

data class HttpResponse(val code: Int, val body: String)

/** Minimal HTTP abstraction so the client can be unit-tested without a network. */
interface HttpTransport {
    /** @throws java.io.IOException on connection problems, java.net.SocketTimeoutException on timeouts. */
    suspend fun get(url: String, headers: Map<String, String>, readTimeoutMs: Int): HttpResponse

    suspend fun postJson(url: String, headers: Map<String, String>, body: String, readTimeoutMs: Int): HttpResponse
}
