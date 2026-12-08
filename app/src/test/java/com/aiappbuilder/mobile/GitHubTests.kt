package com.aiappbuilder.mobile

import com.aiappbuilder.mobile.data.github.*
import com.aiappbuilder.mobile.data.security.KeyValueStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FakeGhHttp(val handler: (String, String, String?) -> GhResponse) : GitHubHttp {
    val calls = mutableListOf<Triple<String, String, String?>>()
    val headersSeen = mutableListOf<Map<String, String>>()
    override suspend fun request(method: String, url: String, headers: Map<String, String>, body: String?): GhResponse {
        calls += Triple(method, url, body); headersSeen += headers; return handler(method, url, body)
    }
    override suspend fun download(url: String, headers: Map<String, String>, dest: File, maxBytes: Long): GhResponse {
        calls += Triple("DOWNLOAD", url, null); headersSeen += headers
        val r = handler("GET", url, null)
        if (r.code == 200) dest.writeText(r.body)
        return r
    }
}

class MemStore : KeyValueStore {
    val m = mutableMapOf<String, Any>()
    override fun getString(key: String) = m[key] as String?
    override fun putString(key: String, value: String) { m[key] = value }
    override fun getLong(key: String) = m[key] as Long?
    override fun putLong(key: String, value: Long) { m[key] = value }
    override fun remove(key: String) { m.remove(key) }
}

private fun ok(body: String, code: Int = 200, headers: Map<String, String> = emptyMap()) = GhResponse(code, headers, body)

class GitHubTests {
    private fun api(h: FakeGhHttp, onUnauth: () -> Unit = {}) = GitHubApi(h, { "tok" }, onUnauth)
    private val repo = GhRepo("me", "app", false, "main", "", true)

    @Test fun gitBlobShaMatchesGit() {
        assertEquals("e69de29bb2d1d6434b8b29ae775ad8c2e48c5391", GitSha.blob(ByteArray(0)))
        assertEquals("ce013625030ba8dba906f756967f9e9ca394464a", GitSha.blob("hello\n".toByteArray()))
    }

    @Test fun deviceFlowHandlesPendingSlowDownAndSuccess() = runBlocking {
        val replies = ArrayDeque(listOf("""{"error":"authorization_pending"}""", """{"error":"slow_down","interval":10}""", """{"access_token":"gho_x"}"""))
        val sleeps = mutableListOf<Long>()
        val http = FakeGhHttp { _, url, _ ->
            if (url.endsWith("/device/code")) ok("""{"device_code":"d","user_code":"AB-CD","verification_uri":"https://github.com/login/device","expires_in":900,"interval":5}""")
            else ok(replies.removeFirst())
        }
        val auth = GitHubAuth(http, FakeCipher(), MemStore(), nowMillis = { 0L }, sleep = { sleeps += it })
        auth.clientId = "cid"
        val code = auth.start()
        assertEquals("AB-CD", code.userCode)
        assertEquals("gho_x", auth.awaitToken(code))
        assertEquals(listOf(5000L, 5000L, 10000L), sleeps)
    }

    @Test fun deviceFlowAccessDenied() {
        val http = FakeGhHttp { _, _, _ -> ok("""{"error":"access_denied"}""") }
        val auth = GitHubAuth(http, FakeCipher(), MemStore(), nowMillis = { 0L }, sleep = {})
        auth.clientId = "cid"
        val e = assertFails<GitHubException> { runBlocking { auth.awaitToken(DeviceCode("d", "u", "v", 900, 5)) } }
        assertEquals(GhErrorKind.UNAUTHORIZED, e.kind)
    }

    @Test fun startWithoutClientIdFails() {
        val auth = GitHubAuth(FakeGhHttp { _, _, _ -> ok("{}") }, FakeCipher(), MemStore())
        assertEquals(GhErrorKind.VALIDATION, assertFails<GitHubException> { runBlocking { auth.start() } }.kind)
    }

    @Test fun tokenIsStoredEncryptedAndCleared() {
        val store = MemStore()
        val auth = GitHubAuth(FakeGhHttp { _, _, _ -> ok("{}") }, FakeCipher(), store)
        auth.saveToken("gho_secret", "me")
        assertFalse(store.m.values.any { it.toString().contains("gho_secret") })
        assertEquals("gho_secret", auth.token())
        assertEquals("me", auth.connectedLogin.value)
        auth.clearLocal()
        assertNull(auth.token()); assertNull(auth.connectedLogin.value)
    }

    @Test fun unauthorizedClearsTokenCallback() {
        var cleared = false
        val a = api(FakeGhHttp { _, _, _ -> ok("""{"message":"Bad credentials"}""", 401) }) { cleared = true }
        assertEquals(GhErrorKind.UNAUTHORIZED, assertFails<GitHubException> { runBlocking { a.currentUser() } }.kind)
        assertTrue(cleared)
    }

    @Test fun errorMapping() {
        fun kind(code: Int, h: Map<String, String> = emptyMap(), body: String = """{"message":"x"}""") =
            assertFails<GitHubException> { runBlocking { api(FakeGhHttp { _, _, _ -> ok(body, code, h) }).currentUser() } }.kind
        assertEquals(GhErrorKind.RATE_LIMIT, kind(403, mapOf("x-ratelimit-remaining" to "0")))
        assertEquals(GhErrorKind.FORBIDDEN, kind(403))
        assertEquals(GhErrorKind.NOT_FOUND, kind(404))
        assertEquals(GhErrorKind.VALIDATION, kind(422))
    }

    @Test fun pushSkipsUnchangedAndCommitsOnce() = runBlocking {
        val same = "same".toByteArray(); val changed = "new".toByteArray()
        val http = FakeGhHttp { m, url, _ ->
            when {
                m == "GET" && url.endsWith("/git/ref/heads/main") -> ok("""{"object":{"sha":"c0"}}""")
                m == "GET" && url.contains("/git/trees/") -> ok("""{"truncated":false,"tree":[{"path":"a.txt","type":"blob","sha":"${GitSha.blob(same)}","size":4}]}""")
                m == "POST" && url.endsWith("/git/blobs") -> ok("""{"sha":"b1"}""", 201)
                m == "GET" && url.endsWith("/git/commits/c0") -> ok("""{"tree":{"sha":"t0"}}""")
                m == "POST" && url.endsWith("/git/trees") -> ok("""{"sha":"t1"}""", 201)
                m == "POST" && url.endsWith("/git/commits") -> ok("""{"sha":"c1"}""", 201)
                m == "PATCH" && url.endsWith("/git/refs/heads/main") -> ok("{}")
                else -> ok("{}", 500)
            }
        }
        val r = api(http).push(repo, "main", "msg", listOf(GhPushFile("a.txt", same), GhPushFile("b.txt", changed)))
        assertEquals(GhPushResult("c1", 1, 1, 0), r)
        assertEquals(1, http.calls.count { it.second.endsWith("/git/blobs") })
        assertEquals(1, http.calls.count { it.first == "PATCH" })
    }

    @Test fun pushRejectsUnsafePathsAndEmptyMessage() {
        val a = api(FakeGhHttp { _, _, _ -> ok("{}") })
        assertFails<IllegalArgumentException> { runBlocking { a.push(repo, "main", " ", listOf(GhPushFile("a", ByteArray(0)))) } }
        assertFalse(GitHubApi.safePath("../x")); assertFalse(GitHubApi.safePath("/x")); assertTrue(GitHubApi.safePath("a/b.kt"))
    }

    @Test fun dispatchSendsRefAndInputs() = runBlocking {
        val http = FakeGhHttp { _, _, _ -> ok("", 204) }
        api(http).dispatchWorkflow(repo, BuildWorkflowTemplate.FILE_NAME, "main", mapOf("variant" to "debug"))
        val (m, url, body) = http.calls.single()
        assertEquals("POST", m); assertTrue(url.endsWith("/actions/workflows/aiappbuilder-user-build.yml/dispatches"))
        assertTrue(body!!.contains("\"ref\":\"main\"") && body.contains("\"variant\":\"debug\""))
    }

    @Test fun artifactDownloadDropsTokenOnRedirect() = runBlocking {
        val http = FakeGhHttp { _, url, _ ->
            if (url.contains("api.github.com")) ok("", 302, mapOf("location" to "https://blob.example/zip")) else ok("ZIPDATA")
        }
        val f = File.createTempFile("art", ".zip")
        api(http).downloadArtifact(repo, 5, f)
        assertEquals("ZIPDATA", f.readText())
        assertTrue(http.headersSeen[0].containsKey("Authorization"))
        assertFalse(http.headersSeen[1].containsKey("Authorization"))
        f.delete(); Unit
    }

    @Test fun workflowTemplateIsValidAndFailsWithoutApk() {
        val y = BuildWorkflowTemplate.YAML
        assertTrue(y.contains("workflow_dispatch:"))
        assertTrue(y.contains("\${{ inputs.module }}"))
        assertFalse(y.contains("@{{"))
        assertTrue(y.contains("if-no-files-found: error"))
        assertTrue(y.contains("No APK was generated"))
    }
}
