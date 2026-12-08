package com.aiappbuilder.mobile.di

import android.content.Context
import com.aiappbuilder.mobile.data.ai.DefaultGeminiRepository
import com.aiappbuilder.mobile.data.ai.GeminiClient
import com.aiappbuilder.mobile.data.ai.GeminiRepository
import com.aiappbuilder.mobile.data.ai.UrlConnectionTransport
import com.aiappbuilder.mobile.data.ai.GeminiTextGenerator
import com.aiappbuilder.mobile.data.ai.ModelCatalog
import com.aiappbuilder.mobile.data.build.AndroidProbe
import com.aiappbuilder.mobile.data.editor.ProjectFileEditor
import com.aiappbuilder.mobile.data.project.ProjectManager
import com.aiappbuilder.mobile.data.release.ApkInspector
import com.aiappbuilder.mobile.data.release.ApkInstaller
import com.aiappbuilder.mobile.data.release.KeystoreManager
import com.aiappbuilder.mobile.data.repair.ErrorFixer
import com.aiappbuilder.mobile.data.repair.FixHistoryStore
import com.aiappbuilder.mobile.data.editor.VersionStore
import com.aiappbuilder.mobile.data.generation.ProjectGenerator
import com.aiappbuilder.mobile.data.github.GitHubApi
import com.aiappbuilder.mobile.data.github.GitHubAuth
import com.aiappbuilder.mobile.data.github.OkHttpGitHubHttp
import com.aiappbuilder.mobile.data.history.GenerationHistoryRepository
import com.aiappbuilder.mobile.data.repository.FileProjectRepository
import com.aiappbuilder.mobile.data.repository.ProjectRepository
import com.aiappbuilder.mobile.data.security.ApiKeyManager
import com.aiappbuilder.mobile.data.security.KeystoreSecretCipher
import com.aiappbuilder.mobile.data.security.SharedPrefsKeyValueStore
import com.aiappbuilder.mobile.data.storage.ProjectStorage
import com.aiappbuilder.mobile.data.workspace.ProjectFileBrowser
import com.aiappbuilder.mobile.data.zip.ZipImportService
import java.io.File

/**
 * Minimal manual dependency container (no DI framework).
 * [init] is called once from [com.aiappbuilder.mobile.AiAppBuilderApp] before any screen exists.
 */
object AppContainer {
    private lateinit var appContext: Context

    fun init(context: Context) {
        if (!::appContext.isInitialized) {
            appContext = context.applicationContext
        }
    }

    // ---- Part 2 ----
    val projectStorage: ProjectStorage by lazy { ProjectStorage(appContext) }

    val projectRepository: ProjectRepository by lazy { FileProjectRepository(projectStorage) }

    val zipImportService: ZipImportService by lazy {
        ZipImportService(appContext, projectStorage, projectRepository)
    }

    // ---- Part 3 ----
    private val secureStore: SharedPrefsKeyValueStore by lazy { SharedPrefsKeyValueStore(appContext) }

    /** Gemini API key, encrypted with a key held in the Android Keystore. */
    val apiKeyManager: ApiKeyManager by lazy { ApiKeyManager(KeystoreSecretCipher(), secureStore) }

    val geminiRepository: GeminiRepository by lazy {
        DefaultGeminiRepository(apiKeyManager, GeminiClient(UrlConnectionTransport()), secureStore)
    }

    val historyRepository: GenerationHistoryRepository by lazy {
        GenerationHistoryRepository(File(appContext.filesDir, "history/generations.json"))
    }

    val projectGenerator: ProjectGenerator by lazy {
        ProjectGenerator(
            ai = geminiRepository,
            storage = projectStorage,
            projects = projectRepository,
            history = historyRepository,
            modelName = { geminiRepository.model.value }
        )
    }

    val projectFileBrowser: ProjectFileBrowser by lazy { ProjectFileBrowser() }

    // ---- Part 4A ----
    val versionStore: VersionStore by lazy { VersionStore(File(appContext.filesDir, "versions")) }

    val projectFileEditor: ProjectFileEditor by lazy { ProjectFileEditor(projectFileBrowser, versionStore) }

    // ---- Part 4B ----
    private val gitHubHttp by lazy { OkHttpGitHubHttp() }

    val gitHubAuth: GitHubAuth by lazy { GitHubAuth(gitHubHttp, KeystoreSecretCipher(), secureStore) }

    val gitHubApi: GitHubApi by lazy { GitHubApi(gitHubHttp, { gitHubAuth.token() }, { gitHubAuth.clearLocal() }) }

    // ---- Part 4C ----
    private val geminiClient by lazy { GeminiClient(UrlConnectionTransport()) }

    val modelCatalog: ModelCatalog by lazy { ModelCatalog(apiKeyManager, geminiClient) }

    val errorFixer: ErrorFixer by lazy {
        ErrorFixer(GeminiTextGenerator(apiKeyManager, geminiClient) { geminiRepository.model.value }, projectFileEditor, projectFileBrowser)
    }

    val fixHistory: FixHistoryStore by lazy { FixHistoryStore(File(appContext.filesDir, "history/fixes.json")) }

    // ---- Part 4D ----
    val projectManager: ProjectManager by lazy { ProjectManager(projectStorage, projectRepository) }

    val keystoreManager: KeystoreManager by lazy {
        KeystoreManager(File(appContext.filesDir, "keystores"), KeystoreSecretCipher(), secureStore)
    }

    val apkInspector: ApkInspector by lazy { ApkInspector(appContext) }

    val apkInstaller: ApkInstaller by lazy { ApkInstaller(appContext) }

    val deviceProbe: AndroidProbe by lazy { AndroidProbe(appContext) }
}
