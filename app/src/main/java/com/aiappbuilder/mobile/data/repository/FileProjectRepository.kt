package com.aiappbuilder.mobile.data.repository

import com.aiappbuilder.mobile.data.storage.ProjectStorage
import com.aiappbuilder.mobile.domain.model.AppProject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Real project repository (replaces the Part 1 placeholder). Projects live in app-private storage; see
 * [ProjectStorage] for the layout. The list is loaded once at start and refreshed after imports / deletions.
 */
class FileProjectRepository(private val storage: ProjectStorage) : ProjectRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    /** null = not loaded yet, so the UI can show its loading state instead of a false "empty" state. */
    private val projects = MutableStateFlow<List<AppProject>?>(null)

    init {
        // Snapshot taken now, so a staging folder created by an import that starts later is never touched.
        val leftovers = storage.snapshotStaging()
        scope.launch {
            leftovers.forEach { it.deleteRecursively() }
            reload()
        }
    }

    override fun observeProjects(): Flow<List<AppProject>> = projects.filterNotNull()

    override suspend fun reload() {
        mutex.withLock {
            projects.value = withContext(Dispatchers.IO) { storage.loadAll() }
        }
    }

    override suspend fun deleteProject(id: String) {
        mutex.withLock {
            withContext(Dispatchers.IO) { storage.delete(id) }
            projects.value = withContext(Dispatchers.IO) { storage.loadAll() }
        }
    }
}
