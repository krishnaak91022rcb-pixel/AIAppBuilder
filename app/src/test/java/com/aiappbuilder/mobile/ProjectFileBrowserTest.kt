package com.aiappbuilder.mobile

import com.aiappbuilder.mobile.data.workspace.FileContent
import com.aiappbuilder.mobile.data.workspace.ProjectFileBrowser
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class ProjectFileBrowserTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var root: File
    private val browser = ProjectFileBrowser(maxTextBytes = 100)

    @Before
    fun setUp() {
        root = tmp.newFolder("source")
        File(root, "app/src").mkdirs()
        File(root, "zeta.txt").writeText("zeta")
        File(root, "Alpha.txt").writeText("alpha")
        File(root, "app/build.gradle.kts").writeText("plugins {}\n")
        File(root, "binary.dat").writeBytes(byteArrayOf(1, 2, 0, 3))
        File(root, "big.txt").writeText("x".repeat(500))
        File(tmp.root, "secret.txt").writeText("outside the project")
    }

    @Test
    fun listsFoldersFirstThenFilesCaseInsensitively() = runTest {
        val names = browser.list(root, "").map { it.name }
        assertEquals(listOf("app", "Alpha.txt", "big.txt", "binary.dat", "zeta.txt"), names)
    }

    @Test
    fun listsSubfoldersWithRelativePaths() = runTest {
        val entries = browser.list(root, "app")
        assertEquals(listOf("app/src", "app/build.gradle.kts"), entries.map { it.relativePath })
        assertTrue(entries.first().isDirectory)
    }

    @Test
    fun readsTextFiles() = runTest {
        val content = browser.read(root, "app/build.gradle.kts") as FileContent.Text
        assertEquals("plugins {}\n", content.text)
        assertFalse(content.truncated)
    }

    @Test
    fun truncatesLargeFiles() = runTest {
        val content = browser.read(root, "big.txt") as FileContent.Text
        assertEquals(100, content.text.length)
        assertTrue(content.truncated)
        assertEquals(500L, content.sizeBytes)
    }

    @Test
    fun detectsBinaryFiles() = runTest {
        assertTrue(browser.read(root, "binary.dat") is FileContent.Binary)
    }

    @Test
    fun rejectsPathsOutsideTheProject() = runTest {
        for (bad in listOf("../secret.txt", "app/../../secret.txt", "/etc/passwd", "app\\x", "a//b", "./zeta.txt")) {
            assertFailsSuspend { browser.read(root, bad) }
            assertFailsSuspend { browser.list(root, bad) }
        }
    }

    @Test
    fun rejectsWrongKindOfPath() = runTest {
        assertFailsSuspend { browser.list(root, "zeta.txt") }
        assertFailsSuspend { browser.read(root, "app") }
        assertFailsSuspend { browser.read(root, "missing.txt") }
    }

    @Test
    fun refusesSymbolicLinksPointingOutside() = runTest {
        val link = File(root, "link.txt")
        try {
            Files.createSymbolicLink(link.toPath(), File(tmp.root, "secret.txt").toPath())
        } catch (e: Exception) {
            assumeTrue("symbolic links not supported here", false)
        }
        assertFailsSuspend { browser.read(root, "link.txt") }
        assertFalse(browser.list(root, "").any { it.name == "link.txt" })
    }

    private suspend inline fun assertFailsSuspend(crossinline block: suspend () -> Unit) {
        try {
            block()
        } catch (e: IllegalArgumentException) {
            return
        }
        throw AssertionError("Expected IllegalArgumentException")
    }
}
