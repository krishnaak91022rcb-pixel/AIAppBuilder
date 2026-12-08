package com.aiappbuilder.mobile.ui.screens.createapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.aiappbuilder.mobile.domain.model.AppProject
import com.aiappbuilder.mobile.domain.model.CodeLanguage
import com.aiappbuilder.mobile.domain.model.GenerationError
import com.aiappbuilder.mobile.domain.model.GenerationErrorKind
import com.aiappbuilder.mobile.domain.model.GenerationRequest
import com.aiappbuilder.mobile.domain.model.GenerationStage
import com.aiappbuilder.mobile.domain.model.UiFramework
import com.aiappbuilder.mobile.ui.components.ChipTone
import com.aiappbuilder.mobile.ui.components.ChoiceChips
import com.aiappbuilder.mobile.ui.components.GlassCard
import com.aiappbuilder.mobile.ui.components.GlassDivider
import com.aiappbuilder.mobile.ui.components.GlassTextField
import com.aiappbuilder.mobile.ui.components.IconBadge
import com.aiappbuilder.mobile.ui.components.PrimaryButton
import com.aiappbuilder.mobile.ui.components.ProjectDetailRows
import com.aiappbuilder.mobile.ui.components.SecondaryButton
import com.aiappbuilder.mobile.ui.components.StatusChip
import com.aiappbuilder.mobile.ui.theme.BlueAccent
import com.aiappbuilder.mobile.ui.theme.CyanAccent
import com.aiappbuilder.mobile.ui.theme.ErrorRed
import com.aiappbuilder.mobile.ui.theme.GlassBorder
import com.aiappbuilder.mobile.ui.theme.Spacing
import com.aiappbuilder.mobile.ui.theme.SuccessGreen
import com.aiappbuilder.mobile.ui.theme.TextMuted
import com.aiappbuilder.mobile.ui.theme.TextPrimary
import com.aiappbuilder.mobile.ui.theme.TextSecondary
import kotlinx.coroutines.delay

/** Shows which model will be used and whether an API key is ready. */
@Composable
internal fun ModelStatusCard(state: CreateUiState, onOpenSettings: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = Icons.Rounded.AutoAwesome, tint = CyanAccent)
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Gemini", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(state.model, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
            Spacer(Modifier.width(Spacing.sm))
            when {
                !state.keyConfigured -> StatusChip("No API key", tone = ChipTone.Reserved)
                state.keyVerified -> StatusChip("Key verified", tone = ChipTone.Success)
                else -> StatusChip("Key not verified", tone = ChipTone.Info)
            }
        }
        if (!state.keyConfigured) {
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "Generating apps needs your own Gemini API key. It is stored encrypted on this device.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            Spacer(Modifier.height(Spacing.sm))
            SecondaryButton(text = "Add API key in Settings", icon = Icons.Rounded.Key, onClick = onOpenSettings)
        }
    }
}

@Composable
internal fun PromptFormCard(
    state: CreateUiState,
    viewModel: CreateAppViewModel
) {
    val form = state.form
    val blocking = state.blockingReason

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text("Describe your app", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Spacer(Modifier.height(Spacing.xs))
        Text(
            "Gemini writes a complete Android Studio project from your description.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )
        Spacer(Modifier.height(Spacing.md))

        GlassTextField(
            value = form.appName,
            onValueChange = viewModel::updateName,
            modifier = Modifier.fillMaxWidth(),
            label = "App name",
            placeholder = "e.g. Habit Tracker",
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
        )
        Spacer(Modifier.height(Spacing.sm))
        GlassTextField(
            value = form.description,
            onValueChange = viewModel::updateDescription,
            modifier = Modifier.fillMaxWidth(),
            label = "What should the app do?",
            placeholder = "e.g. A habit tracker with daily check-ins, streaks and a dark theme",
            singleLine = false,
            minLines = 5,
            supportingText = "${form.description.trim().length} / ${GenerationRequest.MAX_DESCRIPTION}"
        )

        Spacer(Modifier.height(Spacing.md))
        OptionLabel("Language")
        ChoiceChips(
            options = CodeLanguage.values().toList(),
            selected = form.language,
            label = { it.label },
            onSelect = viewModel::setLanguage
        )
        Spacer(Modifier.height(Spacing.sm))
        OptionLabel("UI framework")
        ChoiceChips(
            options = UiFramework.values().toList(),
            selected = form.uiFramework,
            label = { it.label },
            onSelect = viewModel::setUiFramework,
            isEnabled = { !(form.language == CodeLanguage.JAVA && it == UiFramework.COMPOSE) }
        )
        if (form.language == CodeLanguage.JAVA) {
            Spacer(Modifier.height(Spacing.xs))
            Text(
                "Jetpack Compose requires Kotlin, so it is not available with Java.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted
            )
        }
        Spacer(Modifier.height(Spacing.sm))
        OptionLabel("Minimum Android SDK")
        ChoiceChips(
            options = GenerationRequest.MIN_SDK_OPTIONS,
            selected = form.minSdk,
            label = { "API $it" },
            onSelect = viewModel::setMinSdk
        )

        Spacer(Modifier.height(Spacing.md))
        PrimaryButton(
            text = "Generate app",
            icon = Icons.Rounded.AutoAwesome,
            enabled = blocking == null,
            onClick = viewModel::generate
        )
        if (blocking != null && (form.appName.isNotBlank() || form.description.isNotBlank() || !state.keyConfigured)) {
            Spacer(Modifier.height(Spacing.xs))
            Text(blocking, style = MaterialTheme.typography.bodyMedium, color = TextMuted)
        }
        // Honest expectation setting.
        Spacer(Modifier.height(Spacing.sm))
        Text(
            "AI-generated code can contain mistakes. Review it before building. Generation usually takes one to three minutes.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted
        )
    }
}

@Composable
private fun OptionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = TextSecondary,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

private val STAGES = listOf(
    GenerationStage.PREPARING to "Preparing request",
    GenerationStage.GENERATING to "Gemini is writing the project",
    GenerationStage.VALIDATING to "Validating every file",
    GenerationStage.WRITING to "Saving files to app storage",
    GenerationStage.ANALYZING to "Analyzing the project"
)

@Composable
internal fun GeneratingCard(phase: CreatePhase.Generating, onCancel: () -> Unit) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(phase.startedAtMillis) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val elapsedSeconds = ((now - phase.startedAtMillis) / 1000).coerceAtLeast(0)

    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(Spacing.lg)) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text("Generating your app…", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50)),
                color = BlueAccent,
                trackColor = GlassBorder
            )
            STAGES.forEach { (stage, title) ->
                StageRow(
                    title = title,
                    detail = if (stage == phase.progress.stage) phase.progress.detail else null,
                    state = when {
                        stage.ordinal < phase.progress.stage.ordinal -> StageState.Done
                        stage == phase.progress.stage -> StageState.Active
                        else -> StageState.Pending
                    }
                )
            }
            Text(
                "Elapsed: ${elapsedSeconds / 60}:${(elapsedSeconds % 60).toString().padStart(2, '0')}. " +
                    "The AI step has no measurable progress; you can cancel at any time and nothing is saved.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            SecondaryButton(text = "Cancel generation", icon = Icons.Rounded.Close, onClick = onCancel)
        }
    }
}

private enum class StageState { Done, Active, Pending }

@Composable
private fun StageRow(title: String, detail: String?, state: StageState) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        when (state) {
            StageState.Done -> Icon(Icons.Rounded.CheckCircle, null, tint = SuccessGreen, modifier = Modifier.size(22.dp))
            StageState.Active -> CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = BlueAccent
            )
            StageState.Pending -> Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = TextMuted, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = if (detail != null) "$title ($detail)" else title,
            style = MaterialTheme.typography.bodyMedium,
            color = if (state == StageState.Pending) TextMuted else TextPrimary
        )
    }
}

@Composable
internal fun ResultCard(project: AppProject, onOpen: () -> Unit, onNew: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = Icons.Rounded.CheckCircle, tint = SuccessGreen)
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Project generated", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(project.name, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
        }
        val details = project.details
        if (details != null) {
            GlassDivider()
            ProjectDetailRows(details)
        }
        Spacer(Modifier.height(Spacing.sm))
        Text(
            "The project is saved on this device. It has not been compiled: AI-generated code can contain errors. " +
                "Building happens outside the app (for example with the GitHub Actions workflow) in a later part.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted
        )
        Spacer(Modifier.height(Spacing.md))
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            PrimaryButton(text = "Open project workspace", icon = Icons.Rounded.FolderOpen, onClick = onOpen)
            SecondaryButton(text = "Create another app", onClick = onNew)
        }
    }
}

@Composable
internal fun GenerationErrorCard(
    error: GenerationError,
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val keyProblem = error.kind == GenerationErrorKind.NO_API_KEY ||
        error.kind == GenerationErrorKind.INVALID_API_KEY ||
        error.kind == GenerationErrorKind.PERMISSION_DENIED ||
        error.kind == GenerationErrorKind.MODEL_NOT_FOUND
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(Spacing.lg)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            IconBadge(icon = Icons.Rounded.Error, tint = ErrorRed, size = 64.dp)
            Text(
                error.title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                error.message,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(Spacing.sm))
            if (error.retryable) {
                PrimaryButton(text = "Retry", icon = Icons.Rounded.Refresh, onClick = onRetry)
            }
            if (keyProblem) {
                SecondaryButton(text = "Open Settings", icon = Icons.Rounded.Key, onClick = onOpenSettings)
            }
            SecondaryButton(text = "Edit prompt", onClick = onEdit)
        }
    }
}

@Composable
internal fun HistoryLinkButton(onClick: () -> Unit) {
    SecondaryButton(text = "Generation history", icon = Icons.Rounded.History, onClick = onClick)
}
