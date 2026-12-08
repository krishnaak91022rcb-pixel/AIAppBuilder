package com.aiappbuilder.mobile

import com.aiappbuilder.mobile.data.ai.AiTextGenerator
import com.aiappbuilder.mobile.data.ai.GeminiClient
import com.aiappbuilder.mobile.data.editor.ProjectFileEditor
import com.aiappbuilder.mobile.data.editor.VersionStore
import com.aiappbuilder.mobile.data.repair.*
import com.aiappbuilder.mobile.data.workspace.ProjectFileBrowser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RepairTests {
    @get:Rule val tmp = TemporaryFolder()

    private val kotlinLog = """
> Task :app:compileDebugKotlin FAILED
e: file:///home/runner/work/r/r/app/src/main/java/com/x/Main.kt:3:9 Unresolved reference: foo
e: file:///home/runner/work/r/r/app/src/main/java/com/x/Main.kt:3:9 Unresolved reference: foo
/home/runner/work/r/r/app/src/main/java/com/x/A.java:7: error: ';' expected
FAILURE: Build failed with an exception.
""".trimIndent()
    private val files = listOf("app/src/main/java/com/x/Main.kt", "app/src/main/java/com/x/A.java")

    @Test fun parsesErrorsAndMapsToProjectFiles() {
        val e = BuildLogAnalyzer.parse(kotlinLog, files)
        assertEquals(2, e.size) // duplicate removed
        assertEquals(files[0], e[0].file); assertEquals(3, e[0].line); assertEquals("kotlin", e[0].tool)
        assertEquals(files[1], e[1].file); assertEquals("javac", e[1].tool)
    }

    @Test fun fallsBackToGradleMessage() {
        val e = BuildLogAnalyzer.parse("* What went wrong:\nExecution failed for task ':app:x'.\n> boom\n\n* Try:", files)
        assertEquals("gradle", e.single().tool)
    }

    @Test fun redactsSecrets() {
        val r = BuildLogAnalyzer.redact("key AIzaSyA1234567890abcdefghijkl and ghp_abcdefghijklmnopqrstuv storePassword=hunter2")
        assertFalse(r.contains("AIzaSy")); assertFalse(r.contains("ghp_")); assertFalse(r.contains("hunter2"))
    }

    private fun setup(answers: List<String>): Triple<ErrorFixer, File, MutableList<String>> {
        val root = tmp.newFolder()
        File(root, "app/src/main/java/com/x").mkdirs()
        File(root, files[0]).writeText("fun main() {\n  foo()\n}\n")
        File(root, files[1]).writeText("class A {}\n")
        val queue = ArrayDeque(answers); val prompts = mutableListOf<String>()
        val ai = AiTextGenerator { _, user -> prompts += user; queue.removeFirst() }
        val b = ProjectFileBrowser()
        val ed = ProjectFileEditor(b, VersionStore(tmp.newFolder()))
        return Triple(ErrorFixer(ai, ed, b), root, prompts)
    }

    private fun answer(path: String, content: String) =
        org.json.JSONObject().put("explanation", "fix").put("changes", org.json.JSONArray().put(org.json.JSONObject().put("path", path).put("content", content))).toString()

    private fun runner(vararg outcomes: BuildOutcome): BuildRunner { val q = ArrayDeque(outcomes.toList()); return BuildRunner { q.removeFirst() } }

    @Test fun successOnlyWhenRebuildSucceeds() = runBlocking {
        val (fx, root, prompts) = setup(listOf(answer(files[0], "fun main() {\n}\n")))
        val r = fx.run(root, files, runner(BuildOutcome(false, kotlinLog), BuildOutcome(true, "")), approve = { true })
        assertEquals(FixStatus.BUILD_SUCCEEDED, r.status)
        assertEquals("fun main() {\n}\n", File(root, files[0]).readText())
        assertTrue(prompts[0].contains("Unresolved reference")); assertTrue(prompts[0].contains("foo()"))
    }

    @Test fun stillFailingIsNeverReportedAsFixed() = runBlocking {
        val (fx, root, _) = setup(listOf(answer(files[0], "fun main() {\n  bar()\n}\n")))
        val r = fx.run(root, files, runner(BuildOutcome(false, kotlinLog), BuildOutcome(false, kotlinLog)), maxAttempts = 1, approve = { true })
        assertEquals(FixStatus.ATTEMPTS_EXHAUSTED, r.status)
    }

    @Test fun worseResultIsRolledBack() = runBlocking {
        val (fx, root, _) = setup(listOf(answer(files[0], "fun main() {\n  bar()\n}\n")))
        val worse = kotlinLog + "\ne: file:///x/app/src/main/java/com/x/Main.kt:9:1 Unresolved reference: baz"
        val r = fx.run(root, files, runner(BuildOutcome(false, kotlinLog), BuildOutcome(false, worse)), approve = { true })
        assertEquals(FixStatus.WORSE_ROLLED_BACK, r.status)
        assertEquals("fun main() {\n  foo()\n}\n", File(root, files[0]).readText())
    }

    @Test fun rejectedProposalChangesNothing() = runBlocking {
        val (fx, root, _) = setup(listOf(answer(files[0], "fun main() {\n}\n")))
        val r = fx.run(root, files, runner(BuildOutcome(false, kotlinLog)), approve = { false })
        assertEquals(FixStatus.USER_REJECTED, r.status)
        assertEquals("fun main() {\n  foo()\n}\n", File(root, files[0]).readText())
    }

    @Test fun validationBlocksUnknownFilesSecretsAndBrokenBrackets() = runBlocking {
        val bad = listOf(
            answer("app/src/other/Evil.kt", "x"),
            answer(files[0], "fun main() { val k = \"AIzaSyA1234567890abcdefghijkl\" }"),
            answer(files[0], "fun main() {\n")
        )
        for (a in bad) {
            val (fx, root, _) = setup(listOf(a))
            val r = fx.run(root, files, runner(BuildOutcome(false, kotlinLog)), approve = { true })
            assertEquals(FixStatus.VALIDATION_FAILED, r.status)
            assertEquals("fun main() {\n  foo()\n}\n", File(root, files[0]).readText())
        }
    }

    @Test fun alreadyBuildingAndNoErrors() = runBlocking {
        val (fx, root, _) = setup(emptyList())
        assertEquals(FixStatus.BUILD_SUCCEEDED, fx.run(root, files, runner(BuildOutcome(true, "")), approve = { true }).status)
        assertEquals(FixStatus.NO_ERRORS_FOUND, fx.run(root, files, runner(BuildOutcome(false, "nothing useful")), approve = { true }).status)
    }

    @Test fun historyPersistsNewestFirst() {
        var t = 1L
        val h = FixHistoryStore(File(tmp.newFolder("h"), "fixes.json")) { t++ }
        h.record("p1", FixResult(FixStatus.BUILD_SUCCEEDED, emptyList(), "ok"))
        h.record("p1", FixResult(FixStatus.ATTEMPTS_EXHAUSTED, emptyList(), "no"))
        assertEquals(listOf("ATTEMPTS_EXHAUSTED", "BUILD_SUCCEEDED"), h.read().map { it.status })
    }

    @Test fun geminiRetriesTransientErrorsButNotQuota() = runBlocking {
        var calls = 0
        val ok = """{"candidates":[{"content":{"parts":[{"text":"{\"a\":1}"}]},"finishReason":"STOP"}]}"""
        val t = FakeTransport { _ -> calls++; if (calls < 3) com.aiappbuilder.mobile.data.ai.HttpResponse(503, "{}") else com.aiappbuilder.mobile.data.ai.HttpResponse(200, ok) }
        assertEquals("{\"a\":1}", GeminiClient(t).generateJson(TEST_KEY, "gemini-x", "s", "u", pause = {}))
        assertEquals(3, calls)
        calls = 0
        val q = FakeTransport { _ -> calls++; com.aiappbuilder.mobile.data.ai.HttpResponse(429, """{"error":{"status":"RESOURCE_EXHAUSTED","message":"quota"}}""") }
        assertFails<com.aiappbuilder.mobile.data.ai.GeminiException> { runBlocking { GeminiClient(q).generateJson(TEST_KEY, "gemini-x", "s", "u", pause = {}) } }
        assertEquals(1, calls)
    }
}
