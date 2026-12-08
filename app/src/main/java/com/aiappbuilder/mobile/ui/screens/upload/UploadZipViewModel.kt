package com.aiappbuilder.mobile.ui.screens.upload

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aiappbuilder.mobile.data.zip.ImportErrors
import com.aiappbuilder.mobile.di.AppContainer
import com.aiappbuilder.mobile.domain.model.AppProject
import com.aiappbuilder.mobile.domain.model.ImportError
import com.aiappbuilder.mobile.domain.model.ImportException
import com.aiappbuilder.mobile.domain.model.ImportProgress
import com.aiappbuilder.mobile.domain.model.ImportStage
import com.aiappbuilder.mobile.domain.model.ZipFileInfo
import com.aiappbuilder.mobile.domain.model.ZipInspection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface UploadUiState {
    data object Idle : UploadUiState

    /** Reading the ZIP and validating size / structure (nothing is written to disk yet). */
    data class Inspecting(val file: ZipFileInfo, val fraction: Float?) : UploadUiState

    /** The ZIP passed validation and waits for the user to confirm the import. */
    data class Ready(val file: ZipFileInfo, val inspection: ZipInspection) : UploadUiState

    data class Importing(val file: ZipFileInfo, val progress: ImportProgress) : UploadUiState

    data class Success(val project: AppProject) : UploadUiState

    data class Failed(val error: ImportError, val file: ZipFileInfo?) : UploadUiState
}

class UploadZipViewModel : ViewModel() {
    private val service = AppContainer.zipImportService

    private val _state = MutableStateFlow<UploadUiState>(UploadUiState.Idle)
    val state: StateFlow<UploadUiState> = _state.asStateFlow()

    private var job: Job? = null

    /** Called with the document returned by the system file picker (null when the user cancelled it). */
    fun onFilePicked(uri: Uri?) {
        if (uri == null) return
        val current = _state.value
        if (current is UploadUiState.Inspecting || current is UploadUiState.Importing) return

        job?.cancel()
        job = viewModelScope.launch {
            var info: ZipFileInfo? = null
            try {
                val file = service.readFileInfo(uri)
                info = file
                _state.value = UploadUiState.Inspecting(file, null)
                val inspection = service.inspect(file) { fraction ->
                    _state.value = UploadUiState.Inspecting(file, fraction)
                }
                _state.value = UploadUiState.Ready(file, inspection)
            } catch (e: CancellationException) {
                _state.value = UploadUiState.Idle
                throw e
            } catch (e: ImportException) {
                _state.value = UploadUiState.Failed(e.error, info)
            } catch (e: Exception) {
                _state.value = UploadUiState.Failed(ImportErrors.unknown(e.message), info)
            }
        }
    }

    /** Starts extraction of the validated ZIP. */
    fun startImport() {
        val ready = _state.value as? UploadUiState.Ready ?: return
        val file = ready.file
        val inspection = ready.inspection
        _state.value = UploadUiState.Importing(file, ImportProgress(ImportStage.EXTRACTING, null, null))

        job?.cancel()
        job = viewModelScope.launch {
            try {
                val project = service.importZip(file, inspection) { progress ->
                    _state.value = UploadUiState.Importing(file, progress)
                }
                _state.value = UploadUiState.Success(project)
            } catch (e: CancellationException) {
                // Staging files are removed by the service; the validated ZIP can be imported again.
                _state.value = UploadUiState.Ready(file, inspection)
                throw e
            } catch (e: ImportException) {
                _state.value = UploadUiState.Failed(e.error, file)
            } catch (e: Exception) {
                _state.value = UploadUiState.Failed(ImportErrors.unknown(e.message), file)
            }
        }
    }

    /** Cancels a running validation or import. */
    fun cancel() {
        job?.cancel()
    }

    /** Back to the initial screen (ignored while work is running). */
    fun reset() {
        val current = _state.value
        if (current is UploadUiState.Inspecting || current is UploadUiState.Importing) return
        _state.value = UploadUiState.Idle
    }
}
