package com.aiappbuilder.mobile.data.repair

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Persistent record of repair runs (newest first, max 100). */
class FixHistoryStore(private val file: File, private val clock: () -> Long = System::currentTimeMillis) {
    data class Entry(val atMillis: Long, val projectId: String, val status: String, val message: String, val attempts: Int)

    @Synchronized fun record(projectId: String, r: FixResult) {
        val list = JSONArray()
        list.put(JSONObject().put("at", clock()).put("project", projectId).put("status", r.status.name).put("message", r.message.take(500)).put("attempts", r.attempts.size))
        val old = read()
        old.take(99).forEach { list.put(JSONObject().put("at", it.atMillis).put("project", it.projectId).put("status", it.status).put("message", it.message).put("attempts", it.attempts)) }
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(list.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file)) { tmp.copyTo(file, true); tmp.delete() }
    }

    @Synchronized fun read(): List<Entry> {
        if (!file.isFile) return emptyList()
        return try {
            val a = JSONArray(file.readText(Charsets.UTF_8))
            (0 until a.length()).map { val o = a.getJSONObject(it); Entry(o.optLong("at"), o.optString("project"), o.optString("status"), o.optString("message"), o.optInt("attempts")) }
        } catch (e: Exception) { emptyList() }
    }
}
