package com.aiappbuilder.mobile

import com.aiappbuilder.mobile.data.generation.ProjectWriter
import com.aiappbuilder.mobile.domain.model.GenerationErrorKind
import com.aiappbuilder.mobile.domain.model.GenerationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProjectWriterTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val writer = ProjectWriter()

    @Test
    fun writesAllFilesWithExactContent() {
        val target = File(tmp.root, "out")
        val result = writer.write(TestData.validFiles(), target)
        assertEquals(TestData.validFiles().size, result.fileCount)
        val main = File(target, "app/src/main/java/com/example/todo/MainActivity.kt")
        assertTrue(main.isFile)
        assertEquals("package com.example.todo\n\nclass MainActivity\n", main.readText())
    }

    @Test
    fun refusesTraversalAndWritesNothingOutside() {
        val target = File(tmp.root, "out")
        val e = assertFails<GenerationException> {
            writer.write(listOf(TestData.file("../evil.txt", "x")), target)
        }
        assertEquals(GenerationErrorKind.INVALID_PROJECT, e.error.kind)
        assertFalse(File(tmp.root, "evil.txt").exists())
    }

    @Test
    fun refusesAbsolutePaths() {
        val target = File(tmp.root, "out")
        val outside = File(tmp.root, "absolute.txt")
        assertFails<GenerationException> {
            writer.write(listOf(TestData.file(outside.absolutePath, "x")), target)
        }
        assertFalse(outside.exists())
    }

    @Test
    fun neverOverwritesExistingFiles() {
        val target = File(tmp.root, "out")
        writer.write(listOf(TestData.file("a.txt", "first")), target)
        assertFails<GenerationException> { writer.write(listOf(TestData.file("a.txt", "second")), target) }
        assertEquals("first", File(target, "a.txt").readText())
    }

    @Test
    fun refusesFileThatBlocksAFolder() {
        val target = File(tmp.root, "out")
        assertFails<GenerationException> {
            writer.write(listOf(TestData.file("a.txt", "x"), TestData.file("a.txt/b.txt", "y")), target)
        }
    }
}
