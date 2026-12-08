package com.aiappbuilder.mobile.data.repository

import com.aiappbuilder.mobile.domain.model.AppProject
import kotlinx.coroutines.flow.Flow

interface ProjectRepository {
    /** Emits the current list of projects (newest first) once it has been loaded, then on every change. */
    fun observeProjects(): Flow<List<AppProject>>

    /** Re-reads the projects from storage (called after an import finished). */
    suspend fun reload()

    /** Permanently removes a project and its files from app-private storage. */
    suspend fun deleteProject(id: String)
}
