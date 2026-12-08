package com.aiappbuilder.mobile.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiappbuilder.mobile.BuildConfig
import com.aiappbuilder.mobile.data.ai.KeyValidationResult
import com.aiappbuilder.mobile.data.security.ApiKeyStatus
import com.aiappbuilder.mobile.di.AppContainer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsMessage(val text: String, val isError: Boolean)

data class SettingsUiState(
    val appVersion: String = BuildConfig.VERSION_NAME,
    val applicationId: String = BuildConfig.APPLICATION_ID,
    val keyStatus: ApiKeyStatus = ApiKeyStatus.NOT_CONFIGURED,
    val model: String = "",
    val busy: Boolean = false,
    val message: SettingsMessage? = null
)

class SettingsViewModel : ViewModel() {
    private val gemini = AppContainer.geminiRepository

    private data class Local(val busy: Boolean = false, val message: SettingsMessage? = null)

    private val local = MutableStateFlow(Local())
    private var job: Job? = null

    val uiState: StateFlow<SettingsUiState> = combine(gemini.keyStatus, gemini.model, local) { key, model, l ->
        SettingsUiState(keyStatus = key, model = model, busy = l.busy, message = l.message)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(keyStatus = gemini.keyStatus.value, model = gemini.model.value)
    )

    /** Validates the key with a real API request and stores it encrypted only if Google accepts it. */
    fun saveKey(rawKey: String, onStored: () -> Unit) {
        runBusy {
            val result = gemini.validateAndSaveKey(rawKey)
            report(result, "API key verified and stored encrypted on this device.")
            if (result.valid) onStored()
        }
    }

    fun verifyStoredKey() {
        runBusy { report(gemini.verifyStoredKey(), "API key verified.") }
    }

    fun removeKey() {
        gemini.removeKey()
        local.update { it.copy(message = SettingsMessage("API key removed from this device.", false)) }
    }

    fun saveModel(id: String) {
        val problem = gemini.setModel(id)
        local.update {
            it.copy(message = if (problem == null) SettingsMessage("Model saved.", false) else SettingsMessage(problem, true))
        }
    }

    fun resetModel() {
        gemini.resetModel()
        local.update { it.copy(message = SettingsMessage("Default model restored.", false)) }
    }

    fun dismissMessage() {
        local.update { it.copy(message = null) }
    }

    private fun report(result: KeyValidationResult, okText: String) {
        val message = when {
            !result.valid ->
                SettingsMessage(result.error?.message ?: "The key could not be verified.", true)
            result.modelAvailable == false ->
                SettingsMessage(
                    "$okText However, the selected model was not found for this key. Choose another model below.",
                    true
                )
            else -> SettingsMessage(okText, false)
        }
        local.update { it.copy(message = message) }
    }

    private fun runBusy(block: suspend () -> Unit) {
        if (local.value.busy) return
        local.update { it.copy(busy = true, message = null) }
        job = viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                local.update { it.copy(message = SettingsMessage("Verification failed unexpectedly.", true)) }
            } finally {
                local.update { it.copy(busy = false) }
            }
        }
    }
}
