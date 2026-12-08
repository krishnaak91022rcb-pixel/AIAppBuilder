package com.aiappbuilder.mobile.ui.screens.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Redo
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aiappbuilder.mobile.data.editor.EditorLanguage
import com.aiappbuilder.mobile.data.editor.SearchReplace
import com.aiappbuilder.mobile.data.editor.SyntaxHighlighter
import com.aiappbuilder.mobile.data.editor.TokenType
import com.aiappbuilder.mobile.ui.components.GlassTextField
import com.aiappbuilder.mobile.ui.components.SecondaryButton
import com.aiappbuilder.mobile.ui.theme.BlueAccent
import com.aiappbuilder.mobile.ui.theme.CyanAccent
import com.aiappbuilder.mobile.ui.theme.ErrorRed
import com.aiappbuilder.mobile.ui.theme.SuccessGreen
import com.aiappbuilder.mobile.ui.theme.TextMuted
import com.aiappbuilder.mobile.ui.theme.TextPrimary
import com.aiappbuilder.mobile.ui.theme.TextSecondary
import com.aiappbuilder.mobile.ui.theme.WarningAmber
import java.text.DateFormat
import java.util.Date

private val CODE_STYLE = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp, color = TextPrimary)

private fun tokenColor(t: TokenType): Color = when (t) {
    TokenType.KEYWORD -> Color(0xFFC792EA)
    TokenType.STRING -> Color(0xFFA5E075)
    TokenType.COMMENT -> Color(0xFF6B7A90)
    TokenType.NUMBER -> Color(0xFFF78C6C)
    TokenType.TAG, TokenType.KEY, TokenType.HEADING -> Color(0xFF82AAFF)
    TokenType.ATTRIBUTE -> Color(0xFFFFCB6B)
}

private fun highlight(text: String, language: EditorLanguage): AnnotatedString = buildAnnotatedString {
    append(text)
    for (t in SyntaxHighlighter.tokenize(text, language)) {
        if (t.start in 0 until t.end && t.end <= text.length) addStyle(SpanStyle(color = tokenColor(t.type)), t.start, t.end)
    }
}

/** The real code editor: edits the actual project file, autosaves, and keeps older versions. */
@Composable
fun EditorPane(ui: EditorUi, vm: WorkspaceViewModel, modifier: Modifier = Modifier) {
    val language = remember(ui.path) { EditorLanguage.fromPath(ui.path) }
    var field by remember(ui.path) { mutableStateOf(TextFieldValue(ui.text)) }
    LaunchedEffect(ui.externalRev) {
        if (field.text != ui.text) field = TextFieldValue(ui.text, TextRange(minOf(field.selection.end, ui.text.length)))
    }
    var showFind by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var replacement by rememberSaveable { mutableStateOf("") }
    var caseSensitive by rememberSaveable { mutableStateOf(false) }
    var useRegex by rememberSaveable { mutableStateOf(false) }
    var findMessage by remember { mutableStateOf("") }
    var confirmDelete by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        Text(ui.path, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), color = TextPrimary, maxLines = 1)
        Text(
            ui.status.ifEmpty { if (ui.dirty) "Unsaved changes" else "Saved" },
            style = MaterialTheme.typography.bodySmall,
            color = when { ui.status.contains("failed", true) -> ErrorRed; ui.dirty -> WarningAmber; else -> SuccessGreen }
        )
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            ToolIcon(Icons.Rounded.Undo, "Undo", ui.canUndo) { vm.undo() }
            ToolIcon(Icons.Rounded.Redo, "Redo", ui.canRedo) { vm.redo() }
            ToolIcon(Icons.Rounded.Save, "Save", ui.dirty) { vm.save() }
            ToolIcon(Icons.Rounded.Search, "Find and replace", true) { showFind = !showFind }
            ToolIcon(Icons.Rounded.History, "Versions", true) { vm.showVersions(true) }
            ToolIcon(Icons.Rounded.Edit, "Rename", true) { renaming = true }
            ToolIcon(Icons.Rounded.Delete, "Delete", true) { confirmDelete = true }
            ToolIcon(Icons.Rounded.Close, "Close file", true) { vm.closeEditor() }
        }

        if (showFind) {
            val matches = remember(field.text, query, caseSensitive, useRegex) {
                try { SearchReplace.findAll(field.text, query, SearchReplace.Options(caseSensitive, useRegex)) } catch (e: IllegalArgumentException) { null }
            }
            GlassTextField(query, { query = it; findMessage = "" }, Modifier.fillMaxWidth(), label = "Find", isError = matches == null)
            GlassTextField(replacement, { replacement = it }, Modifier.fillMaxWidth(), label = "Replace with")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("Aa", { caseSensitive = !caseSensitive })
                SecondaryButton(".*", { useRegex = !useRegex })
                SecondaryButton("Next", {
                    val list = matches.orEmpty()
                    val next = list.firstOrNull { it.first >= field.selection.end } ?: list.firstOrNull()
                    if (next != null) field = field.copy(selection = TextRange(next.first, next.last + 1))
                }, enabled = !matches.isNullOrEmpty())
                SecondaryButton("Replace all", { findMessage = vm.replaceAll(query, replacement, caseSensitive, useRegex) }, enabled = query.isNotEmpty() && matches != null)
            }
            Text(
                when { matches == null -> "Invalid pattern"; query.isEmpty() -> ""; findMessage.isNotEmpty() -> findMessage; else -> "${matches.size} match(es)" },
                style = MaterialTheme.typography.bodySmall, color = TextSecondary
            )
        }

        if (ui.issues.isNotEmpty()) {
            Text(
                ui.issues.take(3).joinToString("\n") { "Line ${it.line}: ${it.message}" } + if (ui.issues.size > 3) "\n+${ui.issues.size - 3} more" else "",
                style = MaterialTheme.typography.bodySmall, color = ErrorRed
            )
        }

        val vScroll = rememberScrollState()
        val hScroll = rememberScrollState()
        val errorLines = remember(ui.issues) { ui.issues.map { it.line }.toSet() }
        val lineCount = remember(field.text) { field.text.count { it == '\n' } + 1 }
        val gutter = remember(lineCount, errorLines) {
            buildAnnotatedString {
                for (i in 1..lineCount) {
                    if (i in errorLines) { pushStyle(SpanStyle(color = ErrorRed)); append(i.toString()); pop() } else append(i.toString())
                    if (i < lineCount) append("\n")
                }
            }
        }
        val transformation = remember(language) {
            VisualTransformation { t -> TransformedText(highlight(t.text, language), OffsetMapping.Identity) }
        }
        Row(
            modifier = Modifier.weight(1f).fillMaxWidth().background(Color(0x33000000), RoundedCornerShape(12.dp)).verticalScroll(vScroll).padding(vertical = 8.dp)
        ) {
            Text(gutter, style = CODE_STYLE.copy(color = TextMuted, textAlign = TextAlign.End), modifier = Modifier.widthIn(min = 36.dp).padding(horizontal = 6.dp))
            Box(modifier = Modifier.weight(1f).horizontalScroll(hScroll)) {
                BasicTextField(
                    value = field,
                    onValueChange = { new ->
                        val changed = new.text != field.text
                        field = new
                        if (changed) vm.onTextChange(new.text)
                    },
                    textStyle = CODE_STYLE,
                    cursorBrush = SolidColor(CyanAccent),
                    visualTransformation = transformation,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrect = false),
                    modifier = Modifier.widthIn(min = 320.dp).padding(end = 24.dp)
                )
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this file?") },
            text = { Text("${ui.path} will be removed from the project. The last version stays in the version history.") },
            confirmButton = { TextButton({ confirmDelete = false; vm.deleteOpenFile() }) { Text("Delete", color = ErrorRed) } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } }
        )
    }
    if (renaming) {
        var name by remember { mutableStateOf(ui.path.substringAfterLast('/')) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename file") },
            text = { GlassTextField(name, { name = it }, Modifier.fillMaxWidth(), label = "File name") },
            confirmButton = { TextButton({ renaming = false; vm.renameOpenFile(name) }) { Text("Rename") } },
            dismissButton = { TextButton({ renaming = false }) { Text("Cancel") } }
        )
    }
    ui.versions?.let { versions ->
        AlertDialog(
            onDismissRequest = { vm.showVersions(false) },
            title = { Text("Previous versions") },
            text = {
                if (versions.isEmpty()) Text("No older versions yet. A version is stored every time you save a change.")
                else Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    versions.forEach { v ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(v.timestampMillis)), modifier = Modifier.weight(1f))
                            TextButton({ vm.restoreVersion(v.id) }) { Text("Restore") }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ vm.showVersions(false) }) { Text("Close") } }
        )
    }
}

@Composable
private fun ToolIcon(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(icon, contentDescription = description, tint = if (enabled) BlueAccent else TextMuted)
    }
}
