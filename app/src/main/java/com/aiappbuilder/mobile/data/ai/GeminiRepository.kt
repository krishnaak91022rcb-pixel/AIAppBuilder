package com.aiappbuilder.mobile.data.ai

import com.aiappbuilder.mobile.data.security.ApiKeyManager
import com.aiappbuilder.mobile.data.security.ApiKeyStatus
import com.aiappbuilder.mobile.data.security.KeyValueStore
import com.aiappbuilder.mobile.domain.model.GeneratedProject
import com.aiappbuilder.mobile.domain.model.GenerationRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The only thing the project generator needs from the AI layer. */
interface ProjectCodeGenerator {
    suspend fun generateProject(request: GenerationRequest): GeneratedProject
}

/** Outcome of a real API request made to check a key. */
data class KeyValidationResult(
    val valid: Boolean,
    /** Whether the configured model exists and supports generateContent (null = could not be determined). */
    val modelAvailable: Boolean?,
    val error: GeminiException?
)

interface GeminiRepository : ProjectCodeGenerator {
    val keyStatus: StateFlow<ApiKeyStatus>
    val model: StateFlow<String>

    /** Validates [rawKey] with a real API request and stores it (encrypted) only when Google accepts it. */
    suspend fun validateAndSaveKey(rawKey: String): KeyValidationResult

    /** Re-checks the stored key with a real API request. */
    suspend fun verifyStoredKey(): KeyValidationResult

    fun removeKey()

    /** Returns an error message, or null when the model ID was accepted and stored. */
    fun setModel(id: String): String?

    fun resetModel()
}

class DefaultGeminiRepository(
    private val keyManager: ApiKeyManager,
    private val client: GeminiClient,
    private val settings: KeyValueStore,
    private val clock: () -> Long = System::currentTimeMillis
) : GeminiRepository {

    private val _model = MutableStateFlow(settings.getString(MODEL_KEY)?.takeIf { isValidModel(it) } ?: GeminiConfig.DEFAULT_MODEL)

    override val keyStatus: StateFlow<ApiKeyStatus> = keyManager.status
    override val model: StateFlow<String> = _model.asStateFlow()

    override suspend fun validateAndSaveKey(rawKey: String): KeyValidationResult {
        val key = ApiKeyManager.normalize(rawKey)
        val formatProblem = ApiKeyManager.validateFormat(key)
        if (formatProblem != null) {
            return KeyValidationResult(false, null, GeminiException(GeminiErrorKind.NO_API_KEY, formatProblem))
        }
        val result = check(key)
        if (result.valid) {
            if (!keyManager.saveKey(key, clock())) {
                return KeyValidationResult(
                    false,
                    result.modelAvailable,
                    GeminiException(GeminiErrorKind.UNKNOWN, "The key is valid but could not be stored securely on this device.")
                )
            }
        }
        return result
    }

    override suspend fun verifyStoredKey(): KeyValidationResult {
        val key = keyManager.getKey()
            ?: return KeyValidationResult(false, null, GeminiException(GeminiErrorKind.NO_API_KEY, "No API key is stored."))
        val result = check(key)
        if (result.valid) keyManager.markVerified(clock())
        return result
    }

    override fun removeKey() = keyManager.clear()

    override fun setModel(id: String): String? {
        val trimmed = id.trim()
        if (!isValidModel(trimmed)) return "Model IDs may contain letters, digits, dots, dashes and underscores (max 64)."
        settings.putString(MODEL_KEY, trimmed)
        _model.value = trimmed
        return null
    }

    override fun resetModel() {
        settings.remove(MODEL_KEY)
        _model.value = GeminiConfig.DEFAULT_MODEL
    }

    override suspend fun generateProject(request: GenerationRequest): GeneratedProject {
        val key = keyManager.getKey()
            ?: throw GeminiException(GeminiErrorKind.NO_API_KEY, "Add your Gemini API key in Settings first.")
        val project = client.generateProject(key, _model.value, request)
        // Never accept output that contains the user's own key.
        if (project.files.any { it.content.contains(key) } || (project.notes?.contains(key) == true)) {
            throw GeminiException(
                GeminiErrorKind.INVALID_RESPONSE,
                "The AI answer contained a credential and was rejected for your safety.",
                retryable = true
            )
        }
        return project
    }

    private suspend fun check(key: String): KeyValidationResult {
        return try {
            val models = client.listModels(key)
            val current = models.firstOrNull { it.id == _model.value }
            KeyValidationResult(
                valid = true,
                modelAvailable = if (models.isEmpty()) null else (current != null && current.supportsGenerateContent),
                error = null
            )
        } catch (e: GeminiException) {
            KeyValidationResult(valid = false, modelAvailable = null, error = e)
        }
    }

    private fun isValidModel(id: String) = GeminiConfig.MODEL_ID_REGEX.matches(id)

    private companion object {
        const val MODEL_KEY = "gemini_model"
    }
}
