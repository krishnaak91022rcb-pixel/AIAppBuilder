package com.aiappbuilder.mobile

import com.aiappbuilder.mobile.data.editor.*
import com.aiappbuilder.mobile.data.workspace.ProjectFileBrowser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EditorTests {
    @get:Rule val tmp = TemporaryFolder()

    private fun editor(): Triple<ProjectFileEditor, File, VersionStore> {
        val root = tmp.newFolder("src")
        var t = 1000L
        val vs = VersionStore(tmp.newFolder("ver"), maxPerFile = 3) { t++ }
        return Triple(ProjectFileEditor(ProjectFileBrowser(), vs), root, vs)
    }

    @Test fun writeSavesVersionAndRestores() = runBlocking {
        val (ed, root, _) = editor()
        ed.createFile(root, "a/Main.kt", "v1")
        assertTrue(ed.write(root, "a/Main.kt", "v2"))
        assertFalse(ed.write(root, "a/Main.kt", "v2"))
        assertEquals("v2", File(root, "a/Main.kt").readText())
        val versions = ed.listVersions("a/Main.kt")
        assertEquals(1, versions.size)
        ed.restore(root, "a/Main.kt", versions[0].id)
        assertEquals("v1", File(root, "a/Main.kt").readText())
        assertEquals(2, ed.listVersions("a/Main.kt").size)
    }

    @Test fun versionsArePruned() = runBlocking {
        val (ed, root, _) = editor()
        ed.createFile(root, "f.txt", "0")
        for (i in 1..6) ed.write(root, "f.txt", "$i")
        assertEquals(3, ed.listVersions("f.txt").size)
    }

    @Test fun pathTraversalIsRejected() {
        val (ed, root, _) = editor()
        assertFails<IllegalArgumentException> { runBlocking { ed.write(root, "../evil.txt", "x") } }
        assertFails<IllegalArgumentException> { runBlocking { ed.createFile(root, "a/../../evil", "x") } }
        assertFails<IllegalArgumentException> { runBlocking { ed.delete(root, "") } }
    }

    @Test fun renameAndDelete() = runBlocking {
        val (ed, root, _) = editor()
        ed.createFile(root, "a.txt", "hi")
        ed.rename(root, "a.txt", "b/c.txt")
        assertTrue(File(root, "b/c.txt").isFile)
        assertFails<IllegalArgumentException> { runBlocking { ed.createFile(root, "b/c.txt") } }
        ed.delete(root, "b")
        assertFalse(File(root, "b").exists())
    }

    @Test fun bufferUndoRedo() {
        val b = EditorBuffer("a")
        b.edit("ab"); b.edit("abc")
        assertTrue(b.isDirty)
        assertTrue(b.undo()); assertEquals("ab", b.text)
        assertTrue(b.redo()); assertEquals("abc", b.text)
        b.markSaved(); assertFalse(b.isDirty)
        b.undo(); b.edit("x"); assertFalse(b.canRedo)
    }

    @Test fun searchAndReplace() {
        assertEquals(2, SearchReplace.findAll("Foo foo", "foo").size)
        assertEquals(1, SearchReplace.findAll("Foo foo", "foo", SearchReplace.Options(caseSensitive = true)).size)
        assertEquals("x x" to 2, SearchReplace.replaceAll("a a", "a", "x"))
        assertEquals("b1" to 1, SearchReplace.replaceAll("a1", "(a)(\\d)", "b$2", SearchReplace.Options(regex = true)))
        assertFails<IllegalArgumentException> { SearchReplace.findAll("x", "(", SearchReplace.Options(regex = true)) }
    }

    @Test fun diffMarksChanges() {
        val d = LineDiff.diff("a\nb\nc", "a\nB\nc\nd")
        assertEquals(listOf(DiffType.SAME, DiffType.REMOVED, DiffType.ADDED, DiffType.SAME, DiffType.ADDED), d.map { it.type })
        assertFalse(LineDiff.hasChanges(LineDiff.diff("x", "x")))
    }

    @Test fun highlighterFindsTokens() {
        val kt = SyntaxHighlighter.tokenize("val x = \"s\" // c", EditorLanguage.KOTLIN).map { it.type }
        assertEquals(listOf(TokenType.KEYWORD, TokenType.STRING, TokenType.COMMENT), kt)
        assertTrue(SyntaxHighlighter.tokenize("{\"a\": 1}", EditorLanguage.JSON).any { it.type == TokenType.KEY })
        assertTrue(SyntaxHighlighter.tokenize("<a b=\"c\"/>", EditorLanguage.XML).any { it.type == TokenType.ATTRIBUTE })
        assertEquals(EditorLanguage.GRADLE, EditorLanguage.fromPath("app/build.gradle.kts"))
    }

    @Test fun checkerFindsStructuralErrors() {
        assertTrue(CodeChecker.check("fun a() { if (x) { }", EditorLanguage.KOTLIN).isNotEmpty())
        assertTrue(CodeChecker.check("fun a() { val s = \"}\" } // )", EditorLanguage.KOTLIN).isEmpty())
        assertTrue(CodeChecker.check("<a><b></a>", EditorLanguage.XML).isNotEmpty())
        assertTrue(CodeChecker.check("<a><b/></a>", EditorLanguage.XML).isEmpty())
        assertTrue(CodeChecker.check("{\"a\": [1,2}", EditorLanguage.JSON).isNotEmpty())
    }
}
