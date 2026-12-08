package com.aiappbuilder.mobile

import com.aiappbuilder.mobile.data.generation.GeneratedFileValidator
import com.aiappbuilder.mobile.domain.model.CodeLanguage
import com.aiappbuilder.mobile.domain.model.GeneratedFileType
import com.aiappbuilder.mobile.domain.model.GenerationErrorKind
import com.aiappbuilder.mobile.domain.model.GenerationException
import com.aiappbuilder.mobile.domain.model.UiFramework
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneratedFileValidatorTest {
    private val validator = GeneratedFileValidator()
    private val request = TestData.request()

    private fun issues(vararg extra: com.aiappbuilder.mobile.domain.model.GeneratedFile, base: Boolean = true) =
        validator.check(TestData.project((if (base) TestData.validFiles() else emptyList()) + extra), request)

    @Test
    fun acceptsStructurallyCompleteProject() {
        assertTrue(validator.check(TestData.project(), request).isEmpty())
        assertEquals(TestData.validFiles().size, validator.validate(TestData.project(), request).size)
    }

    @Test
    fun acceptsNormalPaths() {
        for (path in listOf("app/src/main/java/com/x/Main.kt", "settings.gradle.kts", ".gitignore", "app/src/main/res/drawable/ic_launcher.xml")) {
            assertNull(path, validator.validatePath(path))
        }
    }

    @Test
    fun rejectsAbsolutePaths() {
        assertNotNull(validator.validatePath("/etc/passwd"))
        assertNotNull(validator.validatePath("C:/Windows/x.txt"))
        assertNotNull(validator.validatePath("c:x.txt"))
    }

    @Test
    fun rejectsTraversal() {
        assertNotNull(validator.validatePath("../evil.txt"))
        assertNotNull(validator.validatePath("app/../../evil.txt"))
        assertNotNull(validator.validatePath("app/./x.kt"))
        assertNotNull(validator.validatePath(".."))
    }

    @Test
    fun rejectsBackslashesEmptySegmentsAndControlCharacters() {
        assertNotNull(validator.validatePath("app\\src\\Main.kt"))
        assertNotNull(validator.validatePath("app//Main.kt"))
        assertNotNull(validator.validatePath("app/Main.kt/"))
        assertNotNull(validator.validatePath(""))
        assertNotNull(validator.validatePath("app/Ma\u0000in.kt"))
        assertNotNull(validator.validatePath("app/Ma\nin.kt"))
    }

    @Test
    fun rejectsHiddenAndForbiddenNames() {
        assertNotNull(validator.validatePath(".git/config"))
        assertNotNull(validator.validatePath("app/.secret/key.txt"))
        assertNotNull(validator.validatePath("local.properties"))
        assertNotNull(validator.validatePath("gradlew"))
        assertNotNull(validator.validatePath("gradle/wrapper/gradle-wrapper.jar"))
        assertNotNull(validator.validatePath("build/outputs/app.txt"))
    }

    @Test
    fun rejectsOverlongAndTooDeepPaths() {
        assertNotNull(validator.validatePath("a/".repeat(20) + "x.kt"))
        assertNotNull(validator.validatePath("a".repeat(300) + ".kt"))
    }

    @Test
    fun detectsDuplicatePathsCaseInsensitively() {
        val result = issues(TestData.file("app/src/main/java/com/example/todo/mainactivity.kt", "package x"))
        assertTrue(result.joinToString(), result.any { it.contains("Duplicate") })
    }

    @Test
    fun detectsExactDuplicates() {
        val result = issues(TestData.file("gradle.properties", "other"))
        assertTrue(result.any { it.contains("Duplicate") })
    }

    @Test
    fun rejectsDisallowedFileTypes() {
        assertTrue(issues(TestData.file("app/src/main/res/drawable/icon.png", "x")).any { it.contains("not allowed") })
        assertTrue(issues(TestData.file("run.sh", "rm -rf /")).any { it.contains("not allowed") })
    }

    @Test
    fun rejectsTypeThatDoesNotMatchExtension() {
        val result = issues(TestData.file("app/src/main/java/com/example/todo/Extra.kt", "x", GeneratedFileType.JAVA))
        assertTrue(result.any { it.contains("does not match") })
    }

    @Test
    fun rejectsEmptyAndBinaryContent() {
        assertTrue(issues(TestData.file("notes.txt", "   ")).any { it.contains("empty") })
        assertTrue(issues(TestData.file("notes.txt", "a\u0000b")).any { it.contains("binary") })
    }

    @Test
    fun rejectsApiKeysInContent() {
        val leaked = TestData.file("app/src/main/java/com/example/todo/Keys.kt", "val k = \"$TEST_KEY\"")
        assertTrue(issues(leaked).any { it.contains("API key") })
    }

    @Test
    fun enforcesSizeAndCountLimits() {
        val small = GeneratedFileValidator(GeneratedFileValidator.Limits(maxFiles = 3, maxFileBytes = 10))
        val result = small.check(TestData.project(), request)
        assertTrue(result.any { it.contains("Too many files") })
        assertTrue(result.any { it.contains("larger than") })
    }

    @Test
    fun rejectsPathThatIsBothFileAndFolder() {
        val result = issues(TestData.file("app/src/main/java/com/example/todo/MainActivity.kt/inner.txt", "x"))
        assertTrue(result.any { it.contains("file and as a folder") })
    }

    @Test
    fun requiresProjectStructure() {
        val onlySource = validator.check(
            TestData.project(listOf(TestData.file("app/src/main/java/com/example/todo/A.kt", "package x"))),
            request
        )
        assertTrue(onlySource.any { it.contains("settings.gradle") })
        assertTrue(onlySource.any { it.contains("AndroidManifest.xml") })
        assertTrue(validator.check(TestData.project(emptyList()), request).isNotEmpty())
    }

    @Test
    fun enforcesSelectedLanguage() {
        val java = validator.check(
            TestData.project(TestData.validFiles()),
            TestData.request(language = CodeLanguage.JAVA, ui = UiFramework.XML_VIEWS)
        )
        assertTrue(java.any { it.contains("Kotlin source was returned") })
        val kotlin = issues(TestData.file("app/src/main/java/com/example/todo/Old.java", "class Old {}"))
        assertTrue(kotlin.any { it.contains("Java source was returned") })
    }

    @Test
    fun validateThrowsGenerationExceptionListingProblems() {
        val bad = TestData.project(TestData.validFiles() + TestData.file("../evil.txt", "x"))
        val e = assertFails<GenerationException> { validator.validate(bad, request) }
        assertEquals(GenerationErrorKind.INVALID_PROJECT, e.error.kind)
        assertTrue(e.error.message.contains("evil.txt"))
    }
}
