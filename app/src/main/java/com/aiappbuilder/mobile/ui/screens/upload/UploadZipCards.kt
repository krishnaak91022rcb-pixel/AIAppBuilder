package com.aiappbuilder.mobile.ui.screens.upload

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aiappbuilder.mobile.domain.model.AppProject
import com.aiappbuilder.mobile.domain.model.ImportError
import com.aiappbuilder.mobile.domain.model.ImportStage
import com.aiappbuilder.mobile.domain.model.ZipLimits
import com.aiappbuilder.mobile.ui.components.ChipTone
import com.aiappbuilder.mobile.ui.components.GlassCard
import com.aiappbuilder.mobile.ui.components.GlassDivider
import com.aiappbuilder.mobile.ui.components.IconBadge
import com.aiappbuilder.mobile.ui.components.InfoRow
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
import com.aiappbuilder.mobile.ui.theme.TextPrimary
import com.aiappbuilder.mobile.ui.theme.TextSecondary
import com.aiappbuilder.mobile.ui.theme.WarningAmber
import com.aiappbuilder.mobile.util.formatBytes

@Composable
internal fun IdleCard(onChoose: () -> Unit) {
    GlassCard(contentPadding = PaddingValues(Spacing.lg)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            IconBadge(icon = Icons.Rounded.FolderZip, tint = CyanAccent, size = 64.dp)
            Text(
                "Import an Android Studio project",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                "Select a .zip containing your project's source code.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(Spacing.sm))
            PrimaryButton(
                text = "Choose ZIP file",
                icon = Icons.Rounded.UploadFile,
                onClick = onChoose
            )
        }
    }
}

@Composable
internal fun RequirementsCard() {
    GlassCard {
        TextLine("1.  Pick a project ZIP from your device (system file picker, no storage permission needed)")
        TextLine("2.  The ZIP is validated: size, file count, unsafe paths and Android project structure")
        TextLine("3.  You confirm, then it is extracted safely into app-private storage")
        TextLine("4.  Gradle files, app module, package name and source folders are detected")
        TextLine("5.  The project appears on the Projects screen")
        GlassDivider()
        TextLine(
            "Limits: ZIP up to ${formatBytes(ZipLimits.MAX_ZIP_BYTES)}, " +
                "extracted size up to ${formatBytes(ZipLimits.MAX_UNCOMPRESSED_BYTES)}, " +
                "up to ${ZipLimits.MAX_ENTRIES} files. Password-protected ZIPs are not supported."
        )
        TextLine("Zip the whole project folder (it must contain settings.gradle or settings.gradle.kts).")
    }
}

@Composable
private fun TextLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = TextSecondary,
        modifier = Modifier.padding(vertical = 4.dp)
    )
}

@Composable
internal fun InspectingCard(state: UploadUiState.Inspecting, onCancel: () -> Unit) {
    GlassCard(contentPadding = PaddingValues(Spacing.lg)) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text("Checking ZIP file…", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(
                state.file.displayName,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            ProgressBar(state.fraction)
            Text(
                "Validating size, file paths and project structure. Nothing is saved yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            SecondaryButton(text = "Cancel", icon = Icons.Rounded.Close, onClick = onCancel)
        }
    }
}

@Composable
internal fun ReadyCard(state: UploadUiState.Ready, onImport: () -> Unit, onChooseAnother: () -> Unit) {
    val file = state.file
    val inspection = state.inspection
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = Icons.Rounded.FolderZip, tint = CyanAccent)
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    file.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    formatBytes(file.sizeBytes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
            Spacer(Modifier.width(Spacing.sm))
            StatusChip("Valid", tone = ChipTone.Success)
        }
        GlassDivider()
        InfoRow("Files", inspection.fileCount.toString())
        InfoRow("Folders", inspection.directoryCount.toString())
        InfoRow("Extracted size", formatBytes(inspection.totalUncompressedBytes))
        if (inspection.topLevelFolder != null) InfoRow("Root folder", inspection.topLevelFolder)
        if (inspection.skippedEntries > 0) {
            InfoRow("Skipped", "${inspection.skippedEntries} system entries (e.g. __MACOSX)")
        }
        GlassDivider()
        CheckLine(inspection.hasSettingsFile, "settings.gradle(.kts) found")
        CheckLine(inspection.hasBuildFile, "build.gradle(.kts) found")
        CheckLine(inspection.hasAndroidManifest, "src/main/AndroidManifest.xml found")
        CheckLine(inspection.hasSourceFolders, "src/main/java or src/main/kotlin found", warnIfMissing = true)
        Spacer(Modifier.height(Spacing.md))
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            PrimaryButton(text = "Import project", icon = Icons.Rounded.UploadFile, onClick = onImport)
            SecondaryButton(text = "Choose a different ZIP", onClick = onChooseAnother)
        }
    }
}

@Composable
private fun CheckLine(ok: Boolean, text: String, warnIfMissing: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
            contentDescription = null,
            tint = if (ok) SuccessGreen else if (warnIfMissing) WarningAmber else ErrorRed,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = if (ok) text else "Not found: $text",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )
    }
}

@Composable
internal fun ImportingCard(state: UploadUiState.Importing, onCancel: () -> Unit) {
    val progress = state.progress
    val title = when (progress.stage) {
        ImportStage.EXTRACTING -> "Extracting files…"
        ImportStage.ANALYZING -> "Analyzing project…"
        ImportStage.SAVING -> "Saving project…"
    }
    GlassCard(contentPadding = PaddingValues(Spacing.lg)) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(
                state.file.displayName,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            ProgressBar(progress.fraction)
            val fraction = progress.fraction
            val detail = progress.detail
            val line = when {
                fraction != null && detail != null -> "${(fraction * 100).toInt()}% · $detail"
                fraction != null -> "${(fraction * 100).toInt()}%"
                detail != null -> detail
                else -> ""
            }
            if (line.isNotEmpty()) {
                Text(line, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
            if (progress.stage == ImportStage.EXTRACTING) {
                SecondaryButton(text = "Cancel import", icon = Icons.Rounded.Close, onClick = onCancel)
            }
        }
    }
}

@Composable
internal fun SuccessCard(project: AppProject, onViewProjects: () -> Unit, onImportAnother: () -> Unit) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = Icons.Rounded.CheckCircle, tint = SuccessGreen)
            Spacer(Modifier.width(Spacing.md))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Project imported", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(
                    project.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val details = project.details
        if (details != null) {
            GlassDivider()
            ProjectDetailRows(details)
        }
        Spacer(Modifier.height(Spacing.md))
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            PrimaryButton(text = "View in Projects", icon = Icons.Rounded.FolderZip, onClick = onViewProjects)
            SecondaryButton(text = "Import another ZIP", onClick = onImportAnother)
        }
    }
}

@Composable
internal fun ErrorCard(error: ImportError, onChooseAnother: () -> Unit) {
    GlassCard(contentPadding = PaddingValues(Spacing.lg)) {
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
            PrimaryButton(text = "Choose another ZIP", icon = Icons.Rounded.UploadFile, onClick = onChooseAnother)
        }
    }
}

/** Determinate bar when [fraction] is known, indeterminate otherwise. */
@Composable
private fun ProgressBar(fraction: Float?, modifier: Modifier = Modifier) {
    val barModifier = modifier
        .fillMaxWidth()
        .height(8.dp)
        .clip(RoundedCornerShape(50))
    if (fraction == null) {
        LinearProgressIndicator(modifier = barModifier, color = BlueAccent, trackColor = GlassBorder)
    } else {
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            modifier = barModifier,
            color = BlueAccent,
            trackColor = GlassBorder
        )
    }
}
