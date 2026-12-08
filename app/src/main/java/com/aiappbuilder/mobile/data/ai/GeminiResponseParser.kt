package com.aiappbuilder.mobile.data.ai

import com.aiappbuilder.mobile.domain.model.GeneratedFile
import com.aiappbuilder.mobile.domain.model.GeneratedFileType
import com.aiappbuilder.mobile.domain.model.GeneratedProject
import org.json.JSONException
import org.json.JSONObject

/** Pure parsing of Gemini REST responses. No Android or network dependencies, fully unit-tested. */
object GeminiResponseParser {

    private val BLOCKING_FINISH_REASONS = setOf(
        "SAFETY", "RECITATION", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII", "IMAGE_SAFETY", "LANGUAGE"
    )

    /** Full pipeline: generateContent response body -> structured project. */
    fun parseGenerateResponse(body: String): GeneratedProject = parseProjectJson(extractText(body))

    /** Returns the model's text (all non-thought parts of the first candidate). */
    fun extractText(body: String): String {
        val root = try {
            JSONObject(body)
        } catch (e: JSONException) {
            throw invalid("The server answer was not valid JSON.")
        }

        val blockReason = root.optJSONObject("promptFeedback")?.optString("blockReason", "")
        if (!blockReason.isNullOrEmpty()) {
            throw GeminiException(
                GeminiErrorKind.BLOCKED,
                "The request was blocked by the model's safety filters ($blockReason). Rephrase the app description."
            )
        }

        val candidates = root.optJSONArray("candidates")
        if (candidates == null || candidates.length() == 0) throw invalid("The AI returned no result.")
        val candidate = candidates.optJSONObject(0) ?: throw invalid("The AI returned an unreadable result.")

        val finishReason = candidate.optString("finishReason", "")
        if (finishReason == "MAX_TOKENS") {
            throw GeminiException(
                GeminiErrorKind.TRUNCATED,
                "The generated project was cut off because it exceeded the output limit. Describe a smaller app and retry.",
                retryable = true
            )
        }
        if (finishReason in BLOCKING_FINISH_REASONS) {
            throw GeminiException(
                GeminiErrorKind.BLOCKED,
                "The response was blocked by the model's safety filters ($finishReason). Rephrase the app description."
            )
        }

        val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
            ?: throw invalid("The AI result contained no content.")
        val text = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) continue
            val piece = part.opt("text")
            if (piece is String) text.append(piece)
        }
        if (text.isBlank()) throw invalid("The AI result was empty.")
        return text.toString()
    }

    /** Parses the JSON document produced under the response schema. Does NOT validate paths or contents. */
    fun parseProjectJson(raw: String): GeneratedProject {
        val json = stripCodeFence(raw)
        val root = try {
            JSONObject(json)
        } catch (e: JSONException) {
            throw invalid("The AI answer was not valid JSON.")
        }

        val array = root.optJSONArray("files") ?: throw invalid("The AI answer has no \"files\" list.")
        if (array.length() == 0) throw invalid("The AI answer contains no files.")

        val files = ArrayList<GeneratedFile>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: throw invalid("File entry #${i + 1} is not an object.")
            val path = item.opt("path") as? String ?: throw invalid("File entry #${i + 1} has no \"path\".")
            val typeId = item.opt("type") as? String ?: throw invalid("File \"${shorten(path)}\" has no \"type\".")
            val content = item.opt("content") as? String
                ?: throw invalid("File \"${shorten(path)}\" has no \"content\".")
            val type = GeneratedFileType.fromId(typeId)
                ?: throw invalid("File \"${shorten(path)}\" has an unsupported type \"${shorten(typeId)}\".")
            files += GeneratedFile(path, type, content)
        }

        return GeneratedProject(
            appName = (root.opt("appName") as? String)?.takeIf { it.isNotBlank() },
            notes = (root.opt("notes") as? String)?.takeIf { it.isNotBlank() },
            files = files
        )
    }

    /** Parses the models.list response. Names look like "models/gemini-3.8-flash". */
    fun parseModels(body: String): List<GeminiModelInfo> {
        val root = try {
            JSONObject(body)
        } catch (e: JSONException) {
            throw invalid("The server answer was not valid JSON.")
        }
        val array = root.optJSONArray("models") ?: return emptyList()
        val result = ArrayList<GeminiModelInfo>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val name = item.optString("name", "").removePrefix("models/")
            if (name.isEmpty()) continue
            val methods = item.optJSONArray("supportedGenerationMethods")
            var supports = false
            if (methods != null) {
                for (j in 0 until methods.length()) {
                    if (methods.optString(j) == "generateContent") supports = true
                }
            }
            result += GeminiModelInfo(name, supports)
        }
        return result
    }

    /** Extracts "message" and "status" from a Google API error body, or null if it has another shape. */
    fun parseApiError(body: String): Pair<String?, String?>? {
        return try {
            val error = JSONObject(body).optJSONObject("error") ?: return null
            val message = error.optString("message", "").ifBlank { null }
            val status = error.optString("status", "").ifBlank { null }
            message to status
        } catch (e: JSONException) {
            null
        }
    }

    private fun stripCodeFence(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val withoutOpening = trimmed.substringAfter('\n', "")
        return withoutOpening.removeSuffix("```").trim()
    }

    private fun shorten(value: String): String =
        value.take(60).map { if (it.isISOControl()) '?' else it }.joinToString("")

    private fun invalid(message: String) = GeminiException(
        GeminiErrorKind.INVALID_RESPONSE,
        message,
        retryable = true
    )
}
