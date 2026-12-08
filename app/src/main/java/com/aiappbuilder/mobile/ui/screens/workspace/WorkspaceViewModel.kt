package com.aiappbuilder.mobile.ui.screens.workspace

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiappbuilder.mobile.data.editor.CodeChecker
import com.aiappbuilder.mobile.data.editor.CodeIssue
import com.aiappbuilder.mobile.data.editor.EditorBuffer
import com.aiappbuilder.mobile.data.editor.EditorLanguage
import com.aiappbuilder.mobile.data.editor.FileVersion
import com.aiappbuilder.mobile.data.editor.SearchReplace
import com.aiappbuilder.mobile.data.workspace.FileContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.aiappbuilder.mobile.data.workspace.FileEntry
import com.aiappbuilder.mobile.di.AppContainer
import com.aiappbuilder.mobile.domain.model.AppProject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/** A file opened in the read-only viewer. */
data class OpenFile(
    val path: String,
    val lines: List<String>,
    val sizeBytes: Long,
    val truncated: Boolean,
    val binary: Boolean,
    val error: String?
)

/** State of the code editor that is shown when a text file is opened. */
data class EditorUi(
    val path: String,
    val text: String,
    val dirty: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val issues: List<CodeIssue> = emptyList(),
    val status: String = "",
    /** Increases whenever the text was changed from outside the text field (undo, redo, replace, restore). */
    val externalRev: Int = 0,
    val versions: List<FileVersion>? = null
)

data class WorkspaceUiState(
    val loading: Boolean = true,
    val project: AppProject? = null,
    val currentPath: String = "",
    val entries: List<FileEntry> = emptyList(),
    val browserError: String? = null,
    val openFile: OpenFile? = null,
    val editor: EditorUi? = null
)

class WorkspaceViewModel(savedStateHandle: SavedStateHandle) : ViewModel() {
    private val projectId: String = savedStateHandle.get<String>(ARG_PROJECT_ID).orEmpty()
    private val repository = AppContainer.projectRepository
    private val browser = AppContainer.projectFileBrowser

    private val _state = MutableStateFlow(WorkspaceUiState())
    val state: StateFlow<WorkspaceUiState> = _state.asStateFlow()

    private var filesLoaded = false
    private val fileEditor = AppContainer.projectFileEditor
    private var buffer: EditorBuffer? = null
    private var saveJob: Job? = null
    private var checkJob: Job? = null
    private var lastEditAt = 0L
    private fun root(): File? = _state.value.project?.rootPath?.let { File(it) }

    init {
        viewModelScope.launch {
            repository.observeProjects()
                .map { list -> list.firstOrNull { it.id == projectId } }
                .distinctUntilChanged()
                .collect { project ->
                    _state.update { it.copy(loading = false, project = project) }
                    if (project != null && !filesLoaded) {
                        filesLoaded = true
                        openDirectory("")
                    }
                }
        }
    }

    fun openDirectory(path: String) {
        val root = _state.value.project?.rootPath ?: return
        viewModelScope.launch {
            try {
                val entries = browser.list(File(root), path)
                _state.update {
                    it.copy(currentPath = path, entries = entries, browserError = null, openFile = null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(browserError = "This folder cannot be opened.") }
            }
        }
    }

    fun openFile(path: String) {
        val root = _state.value.project?.rootPath ?: return
        viewModelScope.launch {
            val opened = try {
                when (val content = browser.read(File(root), path)) {
                    is FileContent.Text -> if (!content.truncated) {
                        buffer = EditorBuffer(content.text)
                        _state.update { it.copy(openFile = null, editor = EditorUi(path, content.text)) }
                        refreshIssues()
                        return@launch
                    } else OpenFile(
                        path = path,
                        lines = content.text.lines().take(MAX_LINES),
                        sizeBytes = content.sizeBytes,
                        truncated = content.truncated || content.text.lines().size > MAX_LINES,
                        binary = false,
                        error = null
                    )
                    is FileContent.Binary -> OpenFile(path, emptyList(), content.sizeBytes, false, true, null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                OpenFile(path, emptyList(), 0L, false, false, "This file cannot be opened.")
            }
            _state.update { it.copy(openFile = opened) }
        }
    }

    /** Handles the back gesture inside the workspace. Returns true if it was consumed. */
    fun navigateBack(): Boolean {
        val current = _state.value
        return when {
            current.editor != null -> {
                closeEditor()
                true
            }
            current.openFile != null -> {
                _state.update { it.copy(openFile = null) }
                true
            }
            current.currentPath.isNotEmpty() -> {
                openDirectory(current.currentPath.substringBeforeLast('/', ""))
                true
            }
            else -> false
        }
    }

    fun closeFile() {
        _state.update { it.copy(openFile = null) }
    }

    // ---- code editor ---------------------------------------------------------------------------------------

    private fun syncEditor(rev: Boolean = false, status: String? = null) {
        val b = buffer ?: return
        _state.update { st ->
            val e = st.editor ?: return@update st
            st.copy(editor = e.copy(
                text = b.text, dirty = b.isDirty, canUndo = b.canUndo, canRedo = b.canRedo,
                externalRev = if (rev) e.externalRev + 1 else e.externalRev, status = status ?: e.status
            ))
        }
    }

    fun onTextChange(newText: String) {
        val b = buffer ?: return
        val now = System.currentTimeMillis()
        b.edit(newText, coalesce = now - lastEditAt < 1000)
        lastEditAt = now
        syncEditor(status = "Unsaved changes")
        refreshIssues()
        saveJob?.cancel()
        saveJob = viewModelScope.launch { delay(AUTOSAVE_MS); saveNow() }
    }

    private fun refreshIssues() {
        val e = _state.value.editor ?: return
        val text = buffer?.text ?: return
        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            delay(400)
            val issues = withContext(Dispatchers.Default) { CodeChecker.check(text, EditorLanguage.fromPath(e.path)) }
            _state.update { st -> st.editor?.let { st.copy(editor = it.copy(issues = issues)) } ?: st }
        }
    }

    fun undo() { if (buffer?.undo() == true) { syncEditor(rev = true, status = "Unsaved changes"); refreshIssues(); scheduleSave() } }
    fun redo() { if (buffer?.redo() == true) { syncEditor(rev = true, status = "Unsaved changes"); refreshIssues(); scheduleSave() } }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch { delay(AUTOSAVE_MS); saveNow() }
    }

    fun save() { saveJob?.cancel(); viewModelScope.launch { saveNow() } }

    /** Writes the buffer to the real project file. Never reports "Saved" unless the write worked. */
    private suspend fun saveNow() {
        val b = buffer ?: return
        val path = _state.value.editor?.path ?: return
        val dir = root() ?: return
        if (!b.isDirty) return
        val snapshot = b.text
        try {
            fileEditor.write(dir, path, snapshot)
            if (b.text == snapshot) b.markSaved()
            syncEditor(status = if (b.isDirty) "Unsaved changes" else "Saved")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            syncEditor(status = "Save failed: ${e.message ?: "unknown error"}")
        }
    }

    /** @return a short message for the user. */
    fun replaceAll(query: String, replacement: String, caseSensitive: Boolean, regex: Boolean): String {
        val b = buffer ?: return ""
        return try {
            val (text, count) = SearchReplace.replaceAll(b.text, query, replacement, SearchReplace.Options(caseSensitive, regex))
            if (count > 0) { b.edit(text); syncEditor(rev = true, status = "Unsaved changes"); refreshIssues(); scheduleSave() }
            "$count replaced"
        } catch (e: IllegalArgumentException) {
            e.message ?: "Invalid search"
        }
    }

    fun closeEditor() {
        saveJob?.cancel()
        viewModelScope.launch {
            saveNow()
            val dirty = buffer?.isDirty == true
            if (!dirty) {
                buffer = null
                _state.update { it.copy(editor = null) }
                openDirectory(_state.value.currentPath)
            }
        }
    }

    fun showVersions(show: Boolean) {
        val path = _state.value.editor?.path ?: return
        _state.update { st -> st.editor?.let { st.copy(editor = it.copy(versions = if (show) fileEditor.listVersions(path) else null)) } ?: st }
    }

    fun restoreVersion(versionId: String) {
        val path = _state.value.editor?.path ?: return
        val dir = root() ?: return
        viewModelScope.launch {
            try {
                saveNow()
                fileEditor.restore(dir, path, versionId)
                val c = browser.read(dir, path)
                if (c is FileContent.Text) { buffer?.edit(c.text); buffer?.markSaved() }
                syncEditor(rev = true, status = "Version restored")
                _state.update { st -> st.editor?.let { st.copy(editor = it.copy(versions = null)) } ?: st }
                refreshIssues()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncEditor(status = "Restore failed: ${e.message ?: "unknown error"}")
            }
        }
    }

    fun createFile(name: String, isFolder: Boolean) {
        val dir = root() ?: return
        val clean = name.trim().trim('/')
        val rel = if (_state.value.currentPath.isEmpty()) clean else _state.value.currentPath + "/" + clean
        viewModelScope.launch {
            try {
                if (isFolder) fileEditor.createFolder(dir, rel) else fileEditor.createFile(dir, rel)
                openDirectory(_state.value.currentPath)
                if (!isFolder) openFile(rel)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(browserError = e.message ?: "Could not create it.") }
            }
        }
    }

    fun deleteOpenFile() {
        val path = _state.value.editor?.path ?: return
        val dir = root() ?: return
        viewModelScope.launch {
            try {
                saveJob?.cancel()
                fileEditor.delete(dir, path)
                buffer = null
                _state.update { it.copy(editor = null) }
                openDirectory(_state.value.currentPath)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncEditor(status = "Delete failed: ${e.message ?: "unknown error"}")
            }
        }
    }

    fun renameOpenFile(newName: String) {
        val path = _state.value.editor?.path ?: return
        val dir = root() ?: return
        val target = path.substringBeforeLast('/', "").let { if (it.isEmpty()) newName.trim() else it + "/" + newName.trim() }
        viewModelScope.launch {
            try {
                saveNow()
                fileEditor.rename(dir, path, target)
                _state.update { st -> st.editor?.let { st.copy(editor = it.copy(path = target)) } ?: st }
                syncEditor(status = "Renamed")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                syncEditor(status = "Rename failed: ${e.message ?: "unknown error"}")
            }
        }
    }

    companion object {
        const val ARG_PROJECT_ID = "projectId"
        private const val MAX_LINES = 4000
        private const val AUTOSAVE_MS = 1500L
    }
}
