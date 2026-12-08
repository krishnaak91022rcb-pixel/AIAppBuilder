package com.aiappbuilder.mobile.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aiappbuilder.mobile.domain.model.ImportedProjectDetails
import com.aiappbuilder.mobile.ui.theme.TextPrimary
import com.aiappbuilder.mobile.ui.theme.TextSecondary
import com.aiappbuilder.mobile.ui.theme.WarningAmber
import com.aiappbuilder.mobile.util.formatBytes

/** Label / value line used in the import and project cards. */
@Composable
fun InfoRow(label: String, value: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            modifier = Modifier.width(112.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
    }
}

/** Amber warning line (non-fatal findings of the import analysis). */
@Composable
fun WarningLine(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            Icons.Rounded.Warning,
            contentDescription = null,
            tint = WarningAmber,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            modifier = Modifier.weight(1f)
        )
    }
}

/** All detected facts about an imported project, as label / value rows. */
@Composable
fun ProjectDetailRows(details: ImportedProjectDetails, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        InfoRow("Application ID", details.applicationId ?: "Not detected")
        if (details.namespace != null && details.namespace != details.applicationId) {
            InfoRow("Namespace", details.namespace)
        }
        if (details.manifestPackage != null &&
            details.manifestPackage != details.applicationId &&
            details.manifestPackage != details.namespace
        ) {
            InfoRow("Manifest package", details.manifestPackage)
        }
        InfoRow("App module", details.appModule ?: "Not detected")
        if (details.modules.isNotEmpty()) {
            InfoRow(
                "Modules",
                details.modules.joinToString("\n") { "${it.gradlePath} (${it.type.label})" }
            )
        }
        val sdk = listOfNotNull(
            details.minSdk?.let { "min $it" },
            details.targetSdk?.let { "target $it" },
            details.compileSdk?.let { "compile $it" }
        )
        if (sdk.isNotEmpty()) InfoRow("SDK", sdk.joinToString(" · "))
        if (details.sourceFolders.isNotEmpty()) {
            InfoRow("Source folders", details.sourceFolders.joinToString("\n"))
        }
        val code = buildList {
            if (details.kotlinFileCount > 0) add("${details.kotlinFileCount} Kotlin")
            if (details.javaFileCount > 0) add("${details.javaFileCount} Java")
        }
        val codeText = (if (code.isEmpty()) "No Kotlin/Java files" else code.joinToString(" · ") + " files") +
            (if (details.usesCompose) " · Compose" else "")
        InfoRow("Code", codeText)
        InfoRow("Size", "${details.fileCount} files · ${formatBytes(details.totalBytes)}")
        InfoRow(
            "Gradle",
            "Wrapper: ${if (details.hasGradleWrapper) "yes" else "no"} · " +
                "Version catalog: ${if (details.hasVersionCatalog) "yes" else "no"}"
        )
        details.warnings.forEach { WarningLine(it) }
    }
}
