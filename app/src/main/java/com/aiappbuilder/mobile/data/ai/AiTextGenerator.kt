package com.aiappbuilder.mobile.data.ai

import com.aiappbuilder.mobile.data.security.ApiKeyManager

/** Sends one prompt to the configured Gemini model and returns the JSON text answer. Fakeable in tests. */
fun interface AiTextGenerator {
    suspend fun generateJson(system: String, user: String): String
}

class GeminiTextGenerator(
    private val keyManager: ApiKeyManager,
    private val client: GeminiClient,
    private val model: () -> String
) : AiTextGenerator {
    override suspend fun generateJson(system: String, user: String): String {
        val key = keyManager.getKey() ?: throw GeminiException(GeminiErrorKind.NO_API_KEY, "Add your Gemini API key in Settings first.")
        val text = client.generateJson(key, model(), system, user)
        if (text.contains(key)) throw GeminiException(GeminiErrorKind.INVALID_RESPONSE, "The AI answer contained a credential and was rejected for your safety.", retryable = true)
        return text
    }
}

/** Asks Google which models this key can really use (nothing is assumed to exist or to be free). */
class ModelCatalog(private val keyManager: ApiKeyManager, private val client: GeminiClient) {
    /** Models that support generateContent, sorted by id. */
    suspend fun available(): List<GeminiModelInfo> {
        val key = keyManager.getKey() ?: throw GeminiException(GeminiErrorKind.NO_API_KEY, "Add your Gemini API key in Settings first.")
        return client.listModels(key).filter { it.supportsGenerateContent && it.id.startsWith("gemini") }.sortedBy { it.id }
    }
}
