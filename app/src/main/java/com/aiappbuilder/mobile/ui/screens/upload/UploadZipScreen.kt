package com.aiappbuilder.mobile.ui.screens.upload

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aiappbuilder.mobile.ui.components.AppTopBar
import com.aiappbuilder.mobile.ui.components.ScreenList
import com.aiappbuilder.mobile.ui.components.SectionTitle

/** MIME types offered by the system picker. The content is verified again by signature, so a wrong type is harmless. */
private val ZIP_MIME_TYPES = arrayOf(
    "application/zip",
    "application/x-zip-compressed",
    "application/x-zip",
    "multipart/x-zip",
    "application/octet-stream"
)

/**
 * ZIP import screen (Part 2). The file is chosen with the Storage Access Framework (ACTION_OPEN_DOCUMENT),
 * which needs no storage permission. Validation, extraction and analysis are done by the ViewModel / service.
 */
@Composable
fun UploadZipScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenProjects: () -> Unit = {},
    viewModel: UploadZipViewModel = viewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        viewModel.onFilePicked(uri)
    }
    val chooseFile: () -> Unit = { picker.launch(ZIP_MIME_TYPES) }

    Column(modifier = modifier) {
        AppTopBar(title = "Upload ZIP", onBack = onBack)
        ScreenList {
            when (val current = state) {
                UploadUiState.Idle -> {
                    item { IdleCard(onChoose = chooseFile) }
                    item { SectionTitle("How it works") }
                    item { RequirementsCard() }
                }
                is UploadUiState.Inspecting -> item {
                    InspectingCard(state = current, onCancel = viewModel::cancel)
                }
                is UploadUiState.Ready -> item {
                    ReadyCard(
                        state = current,
                        onImport = viewModel::startImport,
                        onChooseAnother = chooseFile
                    )
                }
                is UploadUiState.Importing -> item {
                    ImportingCard(state = current, onCancel = viewModel::cancel)
                }
                is UploadUiState.Success -> item {
                    SuccessCard(
                        project = current.project,
                        onViewProjects = onOpenProjects,
                        onImportAnother = viewModel::reset
                    )
                }
                is UploadUiState.Failed -> item {
                    ErrorCard(error = current.error, onChooseAnother = chooseFile)
                }
            }
        }
    }
}
