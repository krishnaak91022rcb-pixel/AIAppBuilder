package com.aiappbuilder.mobile

import com.aiappbuilder.mobile.data.ai.DefaultGeminiRepository
import com.aiappbuilder.mobile.data.ai.GeminiClient
import com.aiappbuilder.mobile.data.ai.GeminiConfig
import com.aiappbuilder.mobile.data.ai.GeminiErrorKind
import com.aiappbuilder.mobile.data.ai.GeminiException
import com.aiappbuilder.mobile.data.ai.HttpResponse
import com.aiappbuilder.mobile.data.security.ApiKeyManager
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class ApiKeyManagerTest {
    private val store = MapStore()
    private val cipher = FakeCipher()
    private val manager = ApiKeyManager(cipher, store)

    @Test
    fun startsNotConfigured() {
        assertFalse(manager.status.value.configured)
        assertNull(manager.getKey())
    }

    @Test
    fun savesEncryptedAndReadsBack() {
        assertTrue(manager.saveKey(TEST_KEY, verifiedAtMillis = 42L))
        assertEquals(TEST_KEY, manager.getKey())
        assertTrue(manager.status.value.configured)
        assertEquals(42L, manager.status.value.verifiedAtMillis)
    }

    @Test
    fun plainKeyIsNeverPersisted() {
        manager.saveKey(TEST_KEY)
        store.values.values.forEach { assertFalse(it.toString().contains(TEST_KEY)) }
        val masked = manager.status.value.maskedKey.orEmpty()
        assertFalse(masked.contains(TEST_KEY))
        assertTrue(masked.startsWith("AIza"))
        assertTrue(masked.endsWith(TEST_KEY.takeLast(4)))
        assertTrue(masked.contains("•"))
    }

    @Test
    fun clearRemovesEverything() {
        manager.saveKey(TEST_KEY)
        manager.clear()
        assertFalse(manager.status.value.configured)
        assertNull(manager.getKey())
        assertTrue(store.values.isEmpty())
    }

    @Test
    fun rejectsMalformedKeys() {
        assertFalse(manager.saveKey("short"))
        assertFalse(manager.saveKey("AIza has spaces inside the key value 123456"))
        assertFalse(manager.saveKey(""))
        assertFalse(manager.status.value.configured)
        assertNotNull(ApiKeyManager.validateFormat("short"))
        assertNull(ApiKeyManager.validateFormat(TEST_KEY))
    }

    @Test
    fun trimsSurroundingWhitespace() {
        assertTrue(manager.saveKey("  $TEST_KEY \n"))
        assertEquals(TEST_KEY, manager.getKey())
    }

    @Test
    fun unreadableKeyIsDiscardedAsNotConfigured() {
        manager.saveKey(TEST_KEY)
        cipher.failDecrypt = true
        assertNull(manager.getKey())
        assertFalse(manager.status.value.configured)
    }

    @Test
    fun shortKeysAreFullyMasked() {
        assertEquals("••••••••", ApiKeyManager.mask("abc"))
    }
}

class GeminiRepositoryKeyValidationTest {
    private val store = MapStore()
    private val manager = ApiKeyManager(FakeCipher(), store)

    private fun newRepo(handler: suspend (RecordedRequest) -> HttpResponse): Pair<DefaultGeminiRepository, FakeTransport> {
        val transport = FakeTransport(handler)
        return DefaultGeminiRepository(manager, GeminiClient(transport), store, clock = { 1234L }) to transport
    }

    @Test
    fun validKeyIsVerifiedWithARealRequestAndStored() = runTest {
        val (repo, transport) = newRepo { HttpResponse(200, TestData.modelsResponse(GeminiConfig.DEFAULT_MODEL)) }
        val result = repo.validateAndSaveKey(TEST_KEY)
        assertTrue(result.valid)
        assertEquals(true, result.modelAvailable)
        assertEquals(1, transport.requests.size)
        assertEquals(TEST_KEY, manager.getKey())
        assertEquals(1234L, repo.keyStatus.value.verifiedAtMillis)
    }

    @Test
    fun rejectedKeyIsNotStored() = runTest {
        val (repo, _) = newRepo { HttpResponse(400, TestData.apiError(400, "API key not valid", "INVALID_ARGUMENT")) }
        val result = repo.validateAndSaveKey(TEST_KEY)
        assertFalse(result.valid)
        assertEquals(GeminiErrorKind.INVALID_API_KEY, result.error?.kind)
        assertFalse(repo.keyStatus.value.configured)
        assertTrue(store.values.isEmpty())
    }

    @Test
    fun networkFailureDuringValidationDoesNotStoreTheKey() = runTest {
        val (repo, _) = newRepo { throw IOException("offline") }
        val result = repo.validateAndSaveKey(TEST_KEY)
        assertFalse(result.valid)
        assertEquals(GeminiErrorKind.NETWORK, result.error?.kind)
        assertFalse(repo.keyStatus.value.configured)
    }

    @Test
    fun malformedKeyFailsWithoutAnyRequest() = runTest {
        val (repo, transport) = newRepo { HttpResponse(200, "{}") }
        val result = repo.validateAndSaveKey("nope")
        assertFalse(result.valid)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun missingModelIsReportedButKeyIsAccepted() = runTest {
        val (repo, _) = newRepo { HttpResponse(200, TestData.modelsResponse("some-other-model")) }
        val result = repo.validateAndSaveKey(TEST_KEY)
        assertTrue(result.valid)
        assertEquals(false, result.modelAvailable)
    }

    @Test
    fun verifyStoredKeyUsesTheStoredKeyAndMarksItVerified() = runTest {
        manager.saveKey(TEST_KEY)
        val (repo, transport) = newRepo { HttpResponse(200, TestData.modelsResponse(GeminiConfig.DEFAULT_MODEL)) }
        assertNull(repo.keyStatus.value.verifiedAtMillis)
        assertTrue(repo.verifyStoredKey().valid)
        assertEquals(TEST_KEY, transport.requests.single().headers["x-goog-api-key"])
        assertEquals(1234L, repo.keyStatus.value.verifiedAtMillis)
    }

    @Test
    fun verifyWithoutKeyFails() = runTest {
        val (repo, _) = newRepo { HttpResponse(200, "{}") }
        assertEquals(GeminiErrorKind.NO_API_KEY, repo.verifyStoredKey().error?.kind)
    }

    @Test
    fun generationRequiresAStoredKey() = runTest {
        val (repo, transport) = newRepo { HttpResponse(200, "{}") }
        try {
            repo.generateProject(TestData.request())
            throw AssertionError("expected GeminiException")
        } catch (e: GeminiException) {
            assertEquals(GeminiErrorKind.NO_API_KEY, e.kind)
        }
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun outputContainingTheUsersKeyIsRejected() = runTest {
        manager.saveKey(TEST_KEY)
        val leaking = TestData.validFiles() + TestData.file("notes.txt", "my key is $TEST_KEY")
        val (repo, _) = newRepo { HttpResponse(200, TestData.generateResponse(TestData.projectJson(leaking))) }
        try {
            repo.generateProject(TestData.request())
            throw AssertionError("expected GeminiException")
        } catch (e: GeminiException) {
            assertEquals(GeminiErrorKind.INVALID_RESPONSE, e.kind)
            assertFalse(e.message.orEmpty().contains(TEST_KEY))
        }
    }

    @Test
    fun removeKeyClearsStatus() = runTest {
        manager.saveKey(TEST_KEY)
        val (repo, _) = newRepo { HttpResponse(200, "{}") }
        repo.removeKey()
        assertFalse(repo.keyStatus.value.configured)
    }

    @Test
    fun modelCanBeChangedValidatedAndReset() {
        val (repo, _) = newRepo { HttpResponse(200, "{}") }
        assertEquals(GeminiConfig.DEFAULT_MODEL, repo.model.value)
        assertNull(repo.setModel("gemini-test-1"))
        assertEquals("gemini-test-1", repo.model.value)
        assertNotNull(repo.setModel("bad model!"))
        assertEquals("gemini-test-1", repo.model.value)
        repo.resetModel()
        assertEquals(GeminiConfig.DEFAULT_MODEL, repo.model.value)
    }
}
