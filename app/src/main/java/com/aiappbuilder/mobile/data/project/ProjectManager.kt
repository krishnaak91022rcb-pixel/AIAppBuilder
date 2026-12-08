package com.aiappbuilder.mobile.data.project

import com.aiappbuilder.mobile.data.repository.ProjectRepository
import com.aiappbuilder.mobile.data.storage.ProjectStorage
import com.aiappbuilder.mobile.domain.model.AppProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Rename and duplicate on top of the existing storage layout (atomic publish, random ids). */
class ProjectManager(private val storage: ProjectStorage, private val repository: ProjectRepository, private val clock: () -> Long = System::currentTimeMillis) {

    suspend fun rename(id: String, newName: String) = withContext(Dispatchers.IO) {
        val name = newName.trim()
        require(name.isNotEmpty() && name.length <= 80 && name.none { it.isISOControl() }) { "Invalid project name" }
        val project = storage.read(id) ?: throw IOException("Project not found")
        storage.writeMetadata(storage.projectDir(id), project.copy(name = name))
        repository.reload()
    }

    /** Copies source files (not build output) into a brand-new project. Returns the new project. */
    suspend fun duplicate(id: String, newName: String? = null): AppProject = withContext(Dispatchers.IO) {
        val project = storage.read(id) ?: throw IOException("Project not found")
        val source = storage.sourceDir(id)
        if (!source.isDirectory) throw IOException("Project files not found")
        val needed = source.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        if (storage.availableBytes() < needed * 2 + 50L * 1024 * 1024) throw IOException("Not enough free storage to duplicate")
        val newId = storage.newId()
        val staging = storage.stagingDir(newId)
        val copy = File(staging, "root")
        try {
            source.walkTopDown().onEnter { it == source || it.name != "build" && it.name != ".gradle" }.forEach { f ->
                if (java.nio.file.Files.isSymbolicLink(f.toPath())) return@forEach
                val target = File(copy, f.relativeTo(source).path)
                if (f.isDirectory) target.mkdirs() else { target.parentFile?.mkdirs(); f.copyTo(target) }
            }
            if (!copy.isDirectory) copy.mkdirs()
            val result = storage.publishFromStaging(newId, staging, copy, project.copy(id = newId, name = newName?.trim()?.ifEmpty { null } ?: "${project.name} (copy)", createdAtMillis = clock()))
            repository.reload()
            result
        } finally { staging.deleteRecursively() }
    }
}
