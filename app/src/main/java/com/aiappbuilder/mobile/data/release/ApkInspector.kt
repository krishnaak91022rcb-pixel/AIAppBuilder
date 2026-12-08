package com.aiappbuilder.mobile.data.release

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

data class ApkInfo(
    val packageName: String, val versionName: String?, val versionCode: Long, val minSdk: Int?, val targetSdk: Int,
    val signerSha256: List<String>, val debuggable: Boolean, val sizeBytes: Long
)

/** Pure comparison used before an APK is offered for install. Empty list = OK. */
object ApkValidator {
    fun validate(info: ApkInfo, expectedPackage: String?, minVersionCode: Long?, requireRelease: Boolean, expectedSigner: String?): List<String> = buildList {
        if (expectedPackage != null && info.packageName != expectedPackage) add("Package is ${info.packageName}, expected $expectedPackage.")
        if (minVersionCode != null && info.versionCode < minVersionCode) add("versionCode ${info.versionCode} is lower than $minVersionCode.")
        if (info.signerSha256.isEmpty()) add("The APK is not signed.")
        if (requireRelease && info.debuggable) add("This is a debuggable (debug) build.")
        if (expectedSigner != null && info.signerSha256.none { it.equals(expectedSigner, true) }) add("The signing certificate does not match the expected keystore.")
    }
}

class ApkInspector(private val context: Context) {
    @Suppress("DEPRECATION")
    fun inspect(file: File): ApkInfo {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val pi = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: throw IllegalArgumentException("Not a valid APK")
        val ai = pi.applicationInfo ?: throw IllegalArgumentException("Not a valid APK")
        val sigs = if (Build.VERSION.SDK_INT >= 28) pi.signingInfo?.apkContentsSigners else pi.signatures
        val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
        return ApkInfo(pi.packageName, pi.versionName, code, if (Build.VERSION.SDK_INT >= 24) ai.minSdkVersion else null, ai.targetSdkVersion,
            sigs?.map { KeystoreManager.sha256Hex(it.toByteArray()) } ?: emptyList(), (ai.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0, file.length())
    }
}

/** Hands an APK to the Android Package Installer (the user confirms the install there). */
class ApkInstaller(private val context: Context) {
    sealed interface Result { data object Started : Result; data object NeedsPermission : Result }

    /** [apk] must be inside filesDir/apks. */
    fun install(apk: File): Result {
        require(apk.canonicalPath.startsWith(File(context.filesDir, "apks").canonicalPath + File.separator)) { "APK is outside the app's APK folder" }
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return Result.NeedsPermission
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        return Result.Started
    }
}
