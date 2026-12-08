package com.aiappbuilder.mobile

import com.aiappbuilder.mobile.data.build.*
import com.aiappbuilder.mobile.data.config.AndroidConfigEditor
import com.aiappbuilder.mobile.data.config.AndroidConfigEditor.Field
import com.aiappbuilder.mobile.data.project.ProjectArchiver
import com.aiappbuilder.mobile.data.release.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class ReleaseTests {
    @get:Rule val tmp = TemporaryFolder()

    private val gradle = """
android {
    namespace = "com.x.app"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.x.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 3
        versionName = "1.2"
    }
}""".trimIndent()

    @Test fun readsAndEditsConfig() {
        val c = AndroidConfigEditor.read(gradle)
        assertEquals("com.x.app", c.applicationId); assertEquals(3, c.versionCode); assertEquals(26, c.minSdk); assertEquals("1.2", c.versionName)
        assertTrue(AndroidConfigEditor.validate(c).isEmpty())
        val edited = AndroidConfigEditor.set(AndroidConfigEditor.set(gradle, Field.VERSION_CODE, "4")!!, Field.VERSION_NAME, "1.3")!!
        assertEquals(4, AndroidConfigEditor.read(edited).versionCode); assertEquals("1.3", AndroidConfigEditor.read(edited).versionName)
        assertNull(AndroidConfigEditor.set("nothing here", Field.MIN_SDK, "21"))
        assertFails<IllegalArgumentException> { AndroidConfigEditor.set(gradle, Field.VERSION_CODE, "4x") }
        assertFails<IllegalArgumentException> { AndroidConfigEditor.set(gradle, Field.VERSION_NAME, "1\"; evil") }
    }

    @Test fun validatesBadConfig() {
        val bad = AndroidConfigEditor.read(gradle.replace("minSdk = 26", "minSdk = 35").replace("com.x.app\"\n        minSdk", "class.x\"\n        minSdk"))
        val p = AndroidConfigEditor.validate(bad)
        assertTrue(p.any { it.contains("minSdk") }); assertNotNull(AndroidConfigEditor.validatePackage("nodots")); assertNotNull(AndroidConfigEditor.validatePackage("com.class.x"))
        assertNull(AndroidConfigEditor.validatePackage("com.example.my_app"))
    }

    @Test fun manifestPermissionsAndAppName() {
        val m = "<manifest xmlns:android=\"x\">\n    <uses-permission android:name=\"android.permission.INTERNET\" />\n    <application/>\n</manifest>"
        val added = AndroidConfigEditor.addPermission(m, "android.permission.CAMERA")
        assertEquals(listOf("android.permission.INTERNET", "android.permission.CAMERA"), AndroidConfigEditor.permissions(added))
        assertEquals(added, AndroidConfigEditor.addPermission(added, "android.permission.CAMERA"))
        assertEquals(listOf("android.permission.CAMERA"), AndroidConfigEditor.permissions(AndroidConfigEditor.removePermission(added, "android.permission.INTERNET")))
        assertFails<IllegalArgumentException> { AndroidConfigEditor.addPermission(m, "bad name\"/>") }
        val s = "<resources><string name=\"app_name\">Old</string></resources>"
        assertEquals("Old", AndroidConfigEditor.appName(s))
        assertTrue(AndroidConfigEditor.setAppName(s, "A & B")!!.contains(">A &amp; B<"))
    }

    @Test fun archiverSkipsBuildOutputAndSecrets() = runBlocking {
        val root = tmp.newFolder("p")
        File(root, "app/src").mkdirs(); File(root, "app/build/x").mkdirs()
        File(root, "app/src/A.kt").writeText("a"); File(root, "app/build/x/o.class").writeText("o")
        File(root, "release.jks").writeText("k"); File(root, "local.properties").writeText("sdk.dir=/x"); File(root, "settings.gradle").writeText("s")
        val dest = File(tmp.root, "out.zip")
        assertEquals(2, ProjectArchiver.export(root, dest, "My App!"))
        val names = ZipFile(dest).use { z -> z.entries().toList().map { it.name } }.sorted()
        assertEquals(listOf("My_App/app/src/A.kt", "My_App/settings.gradle"), names)
    }

    @Test fun keystoreCreateNeverOverwritesAndImportVerifiesPassword() {
        val store = MapStore()
        val km = KeystoreManager(tmp.newFolder("ks"), FakeCipher(), store)
        val pw = "correct-horse".toCharArray()
        val info = km.create("main", "key0", pw, "Test", rememberPassword = true)
        assertEquals(1, km.list().size)
        assertTrue(info.sha256.matches(Regex("([0-9A-F]{2}:){31}[0-9A-F]{2}")))
        assertFails<IllegalArgumentException> { km.create("main", "key0", pw, "Other") }
        assertEquals(info.sha256, km.verify(info.id, pw).sha256)
        assertFails<Exception> { km.verify(info.id, "wrong-password".toCharArray()) }
        assertEquals("correct-horse", String(km.rememberedPassword(info.id)!!))
        assertFalse(store.values.values.any { it.toString().contains("correct-horse") })
        val bytes = java.util.Base64.getDecoder().decode(km.base64ForSecret(info.id))
        val km2 = KeystoreManager(tmp.newFolder("ks2"), FakeCipher(), MapStore())
        assertFails<IllegalArgumentException> { km2.import("copy", bytes, "wrong-password".toCharArray()) }
        assertEquals(info.sha256, km2.import("copy", bytes, pw).sha256)
        assertFails<IllegalArgumentException> { km2.import("copy", bytes, pw) }
        assertFails<IllegalArgumentException> { km.create("short", "k", "123".toCharArray(), "T") }
    }

    @Test fun apkValidator() {
        val info = ApkInfo("com.x.app", "1.0", 5, 26, 34, listOf("AA:BB"), false, 10)
        assertTrue(ApkValidator.validate(info, "com.x.app", 5, true, "aa:bb").isEmpty())
        assertEquals(1, ApkValidator.validate(info, "com.other", null, false, null).size)
        assertTrue(ApkValidator.validate(info.copy(signerSha256 = emptyList()), null, null, false, null).any { it.contains("not signed") })
        assertTrue(ApkValidator.validate(info.copy(debuggable = true), null, null, true, null).any { it.contains("debug") })
        assertTrue(ApkValidator.validate(info, null, 6, false, null).isNotEmpty())
        assertTrue(ApkValidator.validate(info, null, null, false, "FF:FF").isNotEmpty())
    }

    private class FakeProbe(val abis: List<String> = listOf("arm64-v8a"), val free: Long = 10L shl 30, val ram: Long = 8L shl 30,
                            val files: Set<String> = emptySet(), val execs: Set<String> = emptySet(), val runs: Map<String, String> = emptyMap()) : DeviceProbe {
        override fun abis() = abis; override fun freeStorageBytes() = free; override fun totalMemoryBytes() = ram
        override fun exists(path: String) = path in files || path in execs
        override fun isExecutable(path: String) = path in execs
        override fun list(path: String) = (files + execs).filter { it.startsWith("$path/") }.map { it.removePrefix("$path/").substringBefore('/') }.distinct()
        override fun run(command: List<String>) = runs[command.joinToString(" ")]
    }

    @Test fun compatibilityCheckIsHonest() {
        val cfg = LocalBuildConfig("/jdk", "/sdk", "/proj")
        val phone = FakeProbe(files = setOf("/sdk/platforms/android-34/android.jar"), execs = setOf("/jdk/bin/java", "/sdk/build-tools/34.0.0/aapt2", "/proj/gradlew"))
        val r = LocalBuildChecker.check(phone, cfg)
        assertEquals(Verdict.NOT_READY, r.verdict) // java/aapt2 cannot be started on a phone
        assertTrue(r.advice.contains("GitHub Actions"))
        val ok = FakeProbe(files = phone.files, execs = phone.execs, runs = mapOf("/jdk/bin/java -version" to "openjdk version \"17.0.9\" 2023", "/sdk/build-tools/34.0.0/aapt2 version" to "Android Asset Packaging Tool 2.19"))
        assertEquals(Verdict.READY, LocalBuildChecker.check(ok, cfg).verdict)
        assertEquals(Verdict.NOT_READY, LocalBuildChecker.check(FakeProbe(abis = listOf("armeabi-v7a"), files = ok.files, execs = ok.execs, runs = ok.runs), cfg).verdict)
    }

    private fun fakeGradle(dir: File, body: String): LocalBuildConfig {
        val g = File(dir, "gradlew"); g.writeText("#!/bin/sh\n$body\n"); g.setExecutable(true)
        return LocalBuildConfig("/jdk", "/sdk", dir.path)
    }

    @Test fun localRunnerReportsRealExitCodeAndRequiresApk() = runBlocking {
        val fail = tmp.newFolder("f")
        val lines = mutableListOf<String>()
        val r1 = LocalBuildRunner(fakeGradle(fail, "echo 'e: file:///x/A.kt:1:1 Unresolved reference: q'; exit 1"), onLine = { lines += it }).build()
        assertFalse(r1.success); assertTrue(r1.log.contains("Unresolved reference")); assertTrue(lines.isNotEmpty())
        val noApk = tmp.newFolder("n")
        val r2 = LocalBuildRunner(fakeGradle(noApk, "echo done; exit 0")).build()
        assertFalse(r2.success); assertTrue(r2.log.contains("no APK"))
        val good = tmp.newFolder("g")
        val r3 = LocalBuildRunner(fakeGradle(good, "mkdir -p app/build/outputs/apk/debug; echo x > app/build/outputs/apk/debug/app-debug.apk; echo ok")).build()
        assertTrue(r3.success)
        val rel = LocalBuildRunner(fakeGradle(tmp.newFolder("r"), "exit 0"), task = ":app:assembleRelease").build()
        assertFalse(rel.success); assertTrue(rel.log.contains("signing"))
    }
}
