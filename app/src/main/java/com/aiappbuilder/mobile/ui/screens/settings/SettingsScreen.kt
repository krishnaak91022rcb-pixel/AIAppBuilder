package com.aiappbuilder.mobile.ui.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.aiappbuilder.mobile.ui.components.GlassTextField
import com.aiappbuilder.mobile.ui.components.PrimaryButton
import com.aiappbuilder.mobile.ui.components.SecondaryButton
import com.aiappbuilder.mobile.ui.components.WarningLine
import com.aiappbuilder.mobile.ui.theme.ErrorRed
import com.aiappbuilder.mobile.ui.theme.NavyElevated
import com.aiappbuilder.mobile.ui.theme.Spacing
import com.aiappbuilder.mobile.ui.theme.SuccessGreen
import com.aiappbuilder.mobile.ui.theme.TextPrimary
import com.aiappbuilder.mobile.ui.theme.TextSecondary
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aiappbuilder.mobile.ui.components.ChipTone
import com.aiappbuilder.mobile.ui.components.GlassCard
import com.aiappbuilder.mobile.ui.components.GlassDivider
import com.aiappbuilder.mobile.ui.components.ReservedBanner
import com.aiappbuilder.mobile.ui.components.ScreenHeader
import com.aiappbuilder.mobile.ui.components.ScreenList
import com.aiappbuilder.mobile.ui.components.SectionTitle
import com.aiappbuilder.mobile.ui.components.SettingsRow
import com.aiappbuilder.mobile.ui.components.StatusChip
import com.aiappbuilder.mobile.ui.theme.CyanAccent
import com.aiappbuilder.mobile.ui.theme.VioletAccent

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // The key is typed into local UI state only (never saved in a Bundle or ViewModel state).
    var keyInput by remember { mutableStateOf("") }
    var replacing by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var modelInput by remember(state.model) { mutableStateOf(state.model) }

    ScreenList(modifier = modifier) {
        item {
            ScreenHeader(title = "Settings", subtitle = "Preferences and integrations")
        }

        item { SectionTitle("Appearance") }
        item {
            GlassCard {
                SettingsRow(
                    icon = Icons.Rounded.Palette,
                    title = "Theme",
                    subtitle = "Premium dark navy",
                    trailing = { StatusChip("Active", tone = ChipTone.Success) }
                )
            }
        }

        item { SectionTitle("Gemini AI") }
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SettingsRow(
                    icon = Icons.Rounded.Key,
                    title = "Gemini API key",
                    subtitle = if (state.keyStatus.configured) {
                        state.keyStatus.maskedKey ?: "Configured"
                    } else {
                        "Not configured"
                    },
                    trailing = {
                        when {
                            !state.keyStatus.configured -> StatusChip("Not set", tone = ChipTone.Reserved)
                            state.keyStatus.verifiedAtMillis != null -> StatusChip("Verified", tone = ChipTone.Success)
                            else -> StatusChip("Unverified", tone = ChipTone.Info)
                        }
                    }
                )
                GlassDivider()
                if (!state.keyStatus.configured || replacing) {
                    GlassTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = "Gemini API key",
                        placeholder = "Paste your key",
                        enabled = !state.busy,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrect = false
                        ),
                        supportingText = "Checked with a real request to Google, then stored encrypted (Android Keystore)."
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    PrimaryButton(
                        text = if (state.busy) "Verifying…" else "Verify and save key",
                        icon = Icons.Rounded.Key,
                        enabled = !state.busy && keyInput.isNotBlank(),
                        onClick = {
                            viewModel.saveKey(keyInput) {
                                keyInput = ""
                                replacing = false
                            }
                        }
                    )
                    if (state.keyStatus.configured) {
                        Spacer(Modifier.height(Spacing.sm))
                        SecondaryButton(
                            text = "Cancel",
                            onClick = {
                                keyInput = ""
                                replacing = false
                            }
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        SecondaryButton(
                            text = if (state.busy) "Verifying…" else "Verify again",
                            enabled = !state.busy,
                            onClick = viewModel::verifyStoredKey
                        )
                        SecondaryButton(
                            text = "Replace key",
                            enabled = !state.busy,
                            onClick = { replacing = true }
                        )
                        SecondaryButton(
                            text = "Remove key",
                            icon = Icons.Rounded.DeleteOutline,
                            enabled = !state.busy,
                            onClick = { confirmRemove = true }
                        )
                    }
                }
                val message = state.message
                if (message != null) {
                    Spacer(Modifier.height(Spacing.sm))
                    MessageLine(message)
                }
            }
        }
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SettingsRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "Model",
                    subtitle = "Google retires model IDs from time to time. Change it here if generation reports that the model is gone."
                )
                Spacer(Modifier.height(Spacing.sm))
                GlassTextField(
                    value = modelInput,
                    onValueChange = { modelInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = "Model ID",
                    enabled = !state.busy
                )
                Spacer(Modifier.height(Spacing.sm))
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    SecondaryButton(
                        text = "Save model",
                        enabled = !state.busy && modelInput.trim() != state.model,
                        onClick = { viewModel.saveModel(modelInput) }
                    )
                    SecondaryButton(
                        text = "Use default model",
                        enabled = !state.busy,
                        onClick = viewModel::resetModel
                    )
                }
            }
        }

        item { SectionTitle("Integrations") }
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SettingsRow(
                    icon = Icons.Rounded.Cloud,
                    title = "GitHub connection",
                    subtitle = "Not connected. Used for cloud APK builds later.",
                    trailing = { StatusChip("Reserved", tone = ChipTone.Reserved) }
                )
            }
        }
        item {
            ReservedBanner("GitHub connection is reserved for a later part. No GitHub credentials are collected.")
        }

        item { SectionTitle("Security") }
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                SettingsRow(
                    icon = Icons.Rounded.Security,
                    title = "Secrets policy",
                    subtitle = "The Gemini key is stored encrypted with the Android Keystore. No keys are in the source code, history or generated projects.",
                    trailing = { StatusChip("Encrypted", tone = ChipTone.Success) }
                )
            }
        }

        item { SectionTitle("About") }
        item {
            GlassCard {
                SettingsRow(
                    icon = Icons.Rounded.Info,
                    title = "Version",
                    subtitle = state.appVersion
                )
                GlassDivider()
                SettingsRow(
                    icon = Icons.Rounded.Code,
                    title = "Application ID",
                    subtitle = state.applicationId
                )
            }
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove API key?") },
            text = { Text("The encrypted key is deleted from this device. You can add it again later.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeKey()
                    confirmRemove = false
                }) { Text("Remove", color = ErrorRed) }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = false }) { Text("Cancel", color = TextSecondary) }
            },
            containerColor = NavyElevated,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary
        )
    }
}

@Composable
private fun MessageLine(message: SettingsMessage) {
    if (message.isError) {
        WarningLine(message.text)
    } else {
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = SuccessGreen,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(message.text, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
    }
}
