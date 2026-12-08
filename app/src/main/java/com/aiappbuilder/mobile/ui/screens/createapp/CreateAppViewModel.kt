package com.aiappbuilder.mobile.ui.screens.createapp

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiappbuilder.mobile.data.generation.GenerationErrors
import com.aiappbuilder.mobile.di.AppContainer
import com.aiappbuilder.mobile.domain.model.AppProject
import com.aiappbuilder.mobile.domain.model.CodeLanguage
import com.aiappbuilder.mobile.domain.model.GenerationError
import com.aiappbuilder.mobile.domain.model.GenerationErrorKind
import com.aiappbuilder.mobile.domain.model.GenerationException
import com.aiappbuilder.mobile.domain.model.GenerationProgress
import com.aiappbuilder.mobile.domain.model.GenerationRequest
import com.aiappbuilder.mobile.domain.model.GenerationStage
import com.aiappbuilder.mobile.domain.model.UiFramework
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreateForm(
    val appName: String = "",
    val description: String = "",
    val language: CodeLanguage = CodeLanguage.KOTLIN,
    val uiFramework: UiFramework = UiFramework.COMPOSE,
    val minSdk: Int = 26
) {
    fun toRequest() = GenerationRequest(appName, description, language, uiFramework, minSdk)
}

sealed interface CreatePhase {
    data object Editing : CreatePhase
    data class Generating(val progress: GenerationProgress, val startedAtMillis: Long) : CreatePhase
    data class Succeeded(val project: AppProject) : CreatePhase
    data class Failed(val error: GenerationError) : CreatePhase
}

data class CreateUiState(
    val form: CreateForm,
    val phase: CreatePhase,
    val keyConfigured: Boolean,
    val keyVerified: Boolean,
    val model: String
) {
    /** Why the Generate button is disabled (null = enabled). */
    val blockingReason: String?
        get() = when {
            !keyConfigured -> "Add your Gemini API key in Settings first."
            else -> form.toRequest().validationError()
        }
}

class CreateAppViewModel : ViewModel() {
    private val generator = AppContainer.projectGenerator
    private val gemini = AppContainer.geminiRepository

    private val form = MutableStateFlow(CreateForm())
    private val phase = MutableStateFlow<CreatePhase>(CreatePhase.Editing)
    private var job: Job? = null

    val uiState: StateFlow<CreateUiState> = combine(form, phase, gemini.keyStatus, gemini.model) { f, p, key, model ->
        CreateUiState(f, p, key.configured, key.verifiedAtMillis != null, model)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CreateUiState(
            form = form.value,
            phase = phase.value,
            keyConfigured = gemini.keyStatus.value.configured,
            keyVerified = gemini.keyStatus.value.verifiedAtMillis != null,
            model = gemini.model.value
        )
    )

    fun updateName(value: String) = form.update { it.copy(appName = value.take(GenerationRequest.MAX_NAME)) }

    fun updateDescription(value: String) =
        form.update { it.copy(description = value.take(GenerationRequest.MAX_DESCRIPTION)) }

    fun setLanguage(language: CodeLanguage) = form.update {
        // Jetpack Compose needs Kotlin, so Java switches to XML Views automatically.
        it.copy(language = language, uiFramework = if (language == CodeLanguage.JAVA) UiFramework.XML_VIEWS else it.uiFramework)
    }

    fun setUiFramework(framework: UiFramework) = form.update { it.copy(uiFramework = framework) }

    fun setMinSdk(minSdk: Int) = form.update { it.copy(minSdk = minSdk) }

    fun generate() {
        if (phase.value is CreatePhase.Generating) return
        val request = form.value.toRequest()
        val problem = request.validationError()
        if (problem != null) {
            phase.value = CreatePhase.Failed(GenerationErrors.invalidRequest(problem))
            return
        }
        if (!gemini.keyStatus.value.configured) {
            phase.value = CreatePhase.Failed(
                GenerationError(
                    GenerationErrorKind.NO_API_KEY,
                    "Gemini API key needed",
                    "Add your Gemini API key in Settings first.",
                    retryable = false
                )
            )
            return
        }

        val started = System.currentTimeMillis()
        phase.value = CreatePhase.Generating(GenerationProgress(GenerationStage.PREPARING), started)
        job = viewModelScope.launch {
            try {
                val project = generator.generate(request) { progress ->
                    phase.value = CreatePhase.Generating(progress, started)
                }
                phase.value = CreatePhase.Succeeded(project)
            } catch (e: CancellationException) {
                phase.value = CreatePhase.Editing
                throw e
            } catch (e: GenerationException) {
                phase.value = CreatePhase.Failed(e.error)
            } catch (e: Exception) {
                phase.value = CreatePhase.Failed(GenerationErrors.unknown(null))
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }

    /** Back to the form with the entered values kept. */
    fun backToEditing() {
        if (phase.value !is CreatePhase.Generating) phase.value = CreatePhase.Editing
    }

    /** Clears the form for a new app. */
    fun startNew() {
        if (phase.value is CreatePhase.Generating) return
        form.value = CreateForm()
        phase.value = CreatePhase.Editing
    }
}
