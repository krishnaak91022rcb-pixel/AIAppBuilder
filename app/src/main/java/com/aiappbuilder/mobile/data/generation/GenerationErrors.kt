package com.aiappbuilder.mobile.data.generation

import com.aiappbuilder.mobile.data.ai.GeminiErrorKind
import com.aiappbuilder.mobile.data.ai.GeminiException
import com.aiappbuilder.mobile.domain.model.GenerationError
import com.aiappbuilder.mobile.domain.model.GenerationErrorKind

/** User-facing generation errors. Messages never contain API keys. */
object GenerationErrors {

    fun invalidRequest(message: String) = GenerationError(
        GenerationErrorKind.INVALID_REQUEST, "Check your input", message, retryable = false
    )

    fun invalidProject(message: String) = GenerationError(
        GenerationErrorKind.INVALID_PROJECT, "The generated project was rejected", message, retryable = true
    )

    fun storage(detail: String?) = GenerationError(
        GenerationErrorKind.STORAGE,
        "Could not save the project",
        "The generated project could not be written to storage. Nothing was saved." +
            (detail?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") +
            " Free up space and try again.",
        retryable = true
    )

    fun unknown(detail: String?) = GenerationError(
        GenerationErrorKind.UNKNOWN,
        "Generation failed",
        "An unexpected error occurred." + (detail?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""),
        retryable = true
    )

    fun fromGemini(e: GeminiException): GenerationError {
        val (kind, title) = when (e.kind) {
            GeminiErrorKind.NO_API_KEY -> GenerationErrorKind.NO_API_KEY to "Gemini API key needed"
            GeminiErrorKind.INVALID_API_KEY -> GenerationErrorKind.INVALID_API_KEY to "API key rejected"
            GeminiErrorKind.PERMISSION_DENIED -> GenerationErrorKind.PERMISSION_DENIED to "Access denied"
            GeminiErrorKind.QUOTA_EXCEEDED -> GenerationErrorKind.QUOTA_EXCEEDED to "Quota or rate limit reached"
            GeminiErrorKind.MODEL_NOT_FOUND -> GenerationErrorKind.MODEL_NOT_FOUND to "Model not available"
            GeminiErrorKind.BAD_REQUEST -> GenerationErrorKind.BAD_REQUEST to "Request rejected"
            GeminiErrorKind.SERVER_ERROR -> GenerationErrorKind.SERVER to "Gemini is unavailable"
            GeminiErrorKind.TIMEOUT -> GenerationErrorKind.TIMEOUT to "The request timed out"
            GeminiErrorKind.NETWORK -> GenerationErrorKind.NETWORK to "No connection"
            GeminiErrorKind.BLOCKED -> GenerationErrorKind.BLOCKED to "Response blocked"
            GeminiErrorKind.TRUNCATED -> GenerationErrorKind.TRUNCATED to "Response too long"
            GeminiErrorKind.INVALID_RESPONSE -> GenerationErrorKind.INVALID_RESPONSE to "Invalid AI response"
            GeminiErrorKind.UNKNOWN -> GenerationErrorKind.UNKNOWN to "Generation failed"
        }
        return GenerationError(kind, title, e.message.orEmpty().ifBlank { title }, e.retryable)
    }
}
