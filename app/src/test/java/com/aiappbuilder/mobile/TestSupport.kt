package com.aiappbuilder.mobile

import com.aiappbuilder.mobile.data.ai.HttpResponse
import com.aiappbuilder.mobile.data.ai.HttpTransport
import com.aiappbuilder.mobile.data.repository.ProjectRepository
import com.aiappbuilder.mobile.data.security.KeyValueStore
import com.aiappbuilder.mobile.data.security.SecretCipher
import com.aiappbuilder.mobile.domain.model.AppProject
import com.aiappbuilder.mobile.domain.model.CodeLanguage
import com.aiappbuilder.mobile.domain.model.GeneratedFile
import com.aiappbuilder.mobile.domain.model.GeneratedFileType
import com.aiappbuilder.mobile.domain.model.GeneratedProject
import com.aiappbuilder.mobile.domain.model.GenerationRequest
import com.aiappbuilder.mobile.domain.model.UiFramework
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.json.JSONArray
import org.json.JSONObject

/** Runs [block] and returns the thrown exception of type [T]; fails the test if nothing (or something else) is thrown. */
inline fun <reified T : Throwable> assertFails(block: () -> Unit): T {
    try {
        block()
    } catch (e: Throwable) {
        if (e is T) return e
        throw e
    }
    throw AssertionError("Expected ${T::class.java.simpleName} but nothing was thrown")
}

const val TEST_KEY = "AIzaSyTESTKEY0123456789abcdefghijklmnop"

class RecordedRequest(val method: String, val url: String, val headers: Map<String, String>, val body: String?)

class FakeTransport(
    private val handler: suspend (RecordedRequest) -> HttpResponse
) : HttpTransport {
    val requests = mutableListOf<RecordedRequest>()

    override suspend fun get(url: String, headers: Map<String, String>, readTimeoutMs: Int): HttpResponse {
        val request = RecordedRequest("GET", url, headers, null)
        requests += request
        return handler(request)
    }

    override suspend fun postJson(url: String, headers: Map<String, String>, body: String, readTimeoutMs: Int): HttpResponse {
        val request = RecordedRequest("POST", url, headers, body)
        requests += request
        return handler(request)
    }
}

/** Reversible fake "encryption" so the manager can be tested without the Android Keystore. */
class FakeCipher(var failDecrypt: Boolean = false) : SecretCipher {
    override fun encrypt(plain: ByteArray): ByteArray = plain.reversedArray().map { (it + 1).toByte() }.toByteArray()
    override fun decrypt(encrypted: ByteArray): ByteArray {
        if (failDecrypt) throw java.security.GeneralSecurityException("keystore key lost")
        return encrypted.map { (it - 1).toByte() }.toByteArray().reversedArray()
    }
}

class MapStore : KeyValueStore {
    val values = mutableMapOf<String, Any>()
    override fun getString(key: String): String? = values[key] as? String
    override fun putString(key: String, value: String) { values[key] = value }
    override fun getLong(key: String): Long? = values[key] as? Long
    override fun putLong(key: String, value: Long) { values[key] = value }
    override fun remove(key: String) { values.remove(key) }
}

class FakeProjectRepository : ProjectRepository {
    var reloads = 0
    override fun observeProjects(): Flow<List<AppProject>> = flowOf(emptyList())
    override suspend fun reload() { reloads++ }
    override suspend fun deleteProject(id: String) {}
}

object TestData {
    fun request(
        name: String = "Todo",
        description: String = "A simple to-do list app with categories and reminders",
        language: CodeLanguage = CodeLanguage.KOTLIN,
        ui: UiFramework = UiFramework.COMPOSE,
        minSdk: Int = 26
    ) = GenerationRequest(name, description, language, ui, minSdk)

    fun file(path: String, content: String = "content", type: GeneratedFileType? = null): GeneratedFile {
        val ext = path.substringAfterLast('.', "")
        val resolved = type ?: when (ext) {
            "kt" -> GeneratedFileType.KOTLIN
            "java" -> GeneratedFileType.JAVA
            "xml" -> GeneratedFileType.XML
            "gradle", "kts" -> GeneratedFileType.GRADLE
            "properties" -> GeneratedFileType.PROPERTIES
            else -> GeneratedFileType.TEXT
        }
        return GeneratedFile(path, resolved, content)
    }

    /** A minimal but structurally complete Android project for the package com.example.todo. */
    fun validFiles(): List<GeneratedFile> = listOf(
        file("settings.gradle.kts", "rootProject.name = \"Todo\"\ninclude(\":app\")\n"),
        file("build.gradle.kts", "plugins {\n    id(\"com.android.application\") version \"8.3.2\" apply false\n}\n"),
        file("gradle.properties", "android.useAndroidX=true\n"),
        file(
            "app/build.gradle.kts",
            "plugins {\n    id(\"com.android.application\")\n    id(\"org.jetbrains.kotlin.android\")\n}\n" +
                "android {\n    namespace = \"com.example.todo\"\n    compileSdk = 34\n" +
                "    defaultConfig {\n        applicationId = \"com.example.todo\"\n        minSdk = 26\n        targetSdk = 34\n    }\n}\n"
        ),
        file("app/proguard-rules.pro", "# rules\n"),
        file(
            "app/src/main/AndroidManifest.xml",
            "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">\n    <application android:label=\"Todo\"/>\n</manifest>\n"
        ),
        file("app/src/main/java/com/example/todo/MainActivity.kt", "package com.example.todo\n\nclass MainActivity\n"),
        file("app/src/main/res/values/strings.xml", "<resources><string name=\"app_name\">Todo</string></resources>\n")
    )

    fun project(files: List<GeneratedFile> = validFiles()) = GeneratedProject("Todo", "notes", files)

    fun projectJson(files: List<GeneratedFile> = validFiles()): String {
        val array = JSONArray()
        files.forEach {
            array.put(JSONObject().put("path", it.path).put("type", it.type.id).put("content", it.content))
        }
        return JSONObject().put("appName", "Todo").put("notes", "notes").put("files", array).toString()
    }

    /** A generateContent response body whose single candidate contains [text]. */
    fun generateResponse(text: String, finishReason: String = "STOP"): String = JSONObject()
        .put(
            "candidates",
            JSONArray().put(
                JSONObject()
                    .put("finishReason", finishReason)
                    .put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text))))
            )
        ).toString()

    fun modelsResponse(vararg ids: String): String {
        val array = JSONArray()
        ids.forEach {
            array.put(
                JSONObject().put("name", "models/$it")
                    .put("supportedGenerationMethods", JSONArray().put("generateContent"))
            )
        }
        return JSONObject().put("models", array).toString()
    }

    fun apiError(code: Int, message: String, status: String): String = JSONObject()
        .put("error", JSONObject().put("code", code).put("message", message).put("status", status)).toString()
}
