package com.aiappbuilder.mobile.data.history

import com.aiappbuilder.mobile.domain.model.CodeLanguage
import com.aiappbuilder.mobile.domain.model.GenerationRecord
import com.aiappbuilder.mobile.domain.model.GenerationStatus
import com.aiappbuilder.mobile.domain.model.UiFramework
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Local generation history stored as one JSON file in app-private storage (newest first, capped).
 * It holds prompts and results only; API keys are never part of a record.
 */
class GenerationHistoryRepository(private val file: File, private val maxRecords: Int = MAX_RECORDS) {

    private val mutex = Mutex()
    private val state = MutableStateFlow<List<GenerationRecord>?>(null)

    fun observe(): Flow<List<GenerationRecord>> = flow {
        mutex.withLock { ensureLoaded() }
        emitAll(state.filterNotNull())
    }

    suspend fun add(record: GenerationRecord) {
        mutex.withLock {
            ensureLoaded()
            val updated = (listOf(record) + state.value.orEmpty()).take(maxRecords)
            persist(updated)
            state.value = updated
        }
    }

    suspend fun delete(id: String) {
        mutex.withLock {
            ensureLoaded()
            val updated = state.value.orEmpty().filter { it.id != id }
            persist(updated)
            state.value = updated
        }
    }

    suspend fun clear() {
        mutex.withLock {
            ensureLoaded()
            persist(emptyList())
            state.value = emptyList()
        }
    }

    private suspend fun ensureLoaded() {
        if (state.value == null) state.value = withContext(Dispatchers.IO) { readFile() }
    }

    private suspend fun persist(records: List<GenerationRecord>) {
        withContext(Dispatchers.IO) { writeFile(records) }
    }

    private fun readFile(): List<GenerationRecord> {
        if (!file.isFile) return emptyList()
        return try {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val array = root.optJSONArray("records") ?: return emptyList()
            val result = ArrayList<GenerationRecord>(array.length())
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                recordFromJson(item)?.let { result += it }
            }
            result
        } catch (e: JSONException) {
            emptyList()
        } catch (e: IOException) {
            emptyList()
        }
    }

    private fun writeFile(records: List<GenerationRecord>) {
        val parent = file.parentFile
        if (parent != null && !parent.isDirectory && !parent.mkdirs()) throw IOException("Cannot create the history folder")
        val array = JSONArray()
        records.forEach { array.put(recordToJson(it)) }
        val json = JSONObject().put("schema", 1).put("records", array)
        val temp = File(file.path + ".tmp")
        temp.writeText(json.toString(), Charsets.UTF_8)
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
    }

    private fun recordToJson(r: GenerationRecord): JSONObject = JSONObject()
        .put("id", r.id)
        .put("createdAt", r.createdAtMillis)
        .put("appName", r.appName)
        .put("prompt", r.prompt)
        .put("language", r.language.name)
        .put("uiFramework", r.uiFramework.name)
        .put("minSdk", r.minSdk)
        .put("status", r.status.name)
        .put("projectId", r.projectId ?: JSONObject.NULL)
        .put("model", r.model ?: JSONObject.NULL)
        .put("error", r.errorMessage ?: JSONObject.NULL)

    private fun recordFromJson(j: JSONObject): GenerationRecord? {
        val id = j.optString("id", "")
        if (id.isEmpty()) return null
        return try {
            GenerationRecord(
                id = id,
                createdAtMillis = j.optLong("createdAt", 0L),
                appName = j.optString("appName", ""),
                prompt = j.optString("prompt", ""),
                language = CodeLanguage.valueOf(j.optString("language", CodeLanguage.KOTLIN.name)),
                uiFramework = UiFramework.valueOf(j.optString("uiFramework", UiFramework.COMPOSE.name)),
                minSdk = j.optInt("minSdk", 26),
                status = GenerationStatus.valueOf(j.optString("status", GenerationStatus.FAILED.name)),
                projectId = j.stringOrNull("projectId"),
                model = j.stringOrNull("model"),
                errorMessage = j.stringOrNull("error")
            )
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun JSONObject.stringOrNull(name: String): String? =
        if (has(name) && !isNull(name)) optString(name).takeIf { it.isNotEmpty() } else null

    companion object {
        const val MAX_RECORDS = 200
    }
}
