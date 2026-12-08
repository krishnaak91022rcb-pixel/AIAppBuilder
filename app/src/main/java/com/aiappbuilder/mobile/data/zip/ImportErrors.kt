package com.aiappbuilder.mobile.data.zip

import com.aiappbuilder.mobile.domain.model.ImportError
import com.aiappbuilder.mobile.domain.model.ImportErrorCode
import com.aiappbuilder.mobile.domain.model.ZipLimits
import com.aiappbuilder.mobile.util.formatBytes
import java.io.EOFException
import java.io.FileNotFoundException
import java.io.IOException
import java.util.zip.ZipException
import com.aiappbuilder.mobile.domain.model.ImportException

/** Factory for every user-facing import error, so the wording lives in one place. */
object ImportErrors {

    fun cannotOpen() = ImportError(
        ImportErrorCode.CANNOT_OPEN,
        "Cannot open the file",
        "The selected file could not be opened. It may have been moved or deleted, or access to it was lost. Please choose the ZIP file again."
    )

    fun empty() = ImportError(
        ImportErrorCode.EMPTY_FILE,
        "The ZIP file is empty",
        "The selected file contains no data or no files. Choose a ZIP that contains your Android Studio project."
    )

    fun notAZip() = ImportError(
        ImportErrorCode.NOT_A_ZIP,
        "Not a ZIP file",
        "The selected file is not a valid ZIP archive. Choose a .zip file created from your Android Studio project folder (formats such as .rar, .7z or .tar.gz are not supported)."
    )

    fun corrupt(detail: String?) = ImportError(
        ImportErrorCode.CORRUPT_ZIP,
        "Corrupted ZIP file",
        "The ZIP archive is damaged or incomplete and cannot be read." +
            (detail?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") +
            " Download or create the ZIP again and retry."
    )

    fun encrypted() = ImportError(
        ImportErrorCode.ENCRYPTED_ZIP,
        "Password-protected ZIP",
        "Encrypted or password-protected ZIP files are not supported. Create a ZIP without a password and try again."
    )

    fun zipTooLarge(sizeBytes: Long) = ImportError(
        ImportErrorCode.ZIP_TOO_LARGE,
        "ZIP file is too large",
        "This file is ${formatBytes(sizeBytes)}. The maximum supported ZIP size is ${formatBytes(ZipLimits.MAX_ZIP_BYTES)}. Remove build outputs (build/, .gradle/, .git/) from the project and zip it again."
    )

    fun contentTooLarge() = ImportError(
        ImportErrorCode.CONTENT_TOO_LARGE,
        "Project is too large",
        "The extracted project would be larger than ${formatBytes(ZipLimits.MAX_UNCOMPRESSED_BYTES)}. Remove build outputs (build/, .gradle/, .git/) and large media files, then zip it again."
    )

    fun fileTooLarge(name: String) = ImportError(
        ImportErrorCode.FILE_TOO_LARGE,
        "A file inside the ZIP is too large",
        "\"${display(name)}\" is larger than ${formatBytes(ZipLimits.MAX_ENTRY_BYTES)}, which is the limit for a single file."
    )

    fun tooManyEntries() = ImportError(
        ImportErrorCode.TOO_MANY_ENTRIES,
        "Too many files",
        "The ZIP contains more than ${ZipLimits.MAX_ENTRIES} files and folders. Remove build outputs (build/, .gradle/, .git/, node_modules/) and zip it again."
    )

    fun suspiciousCompression() = ImportError(
        ImportErrorCode.SUSPICIOUS_COMPRESSION,
        "Suspicious ZIP content",
        "The archive expands to an unusually large size compared to the file itself (possible ZIP bomb). The import was stopped and nothing was saved."
    )

    fun unsafeEntry(name: String, reason: String) = ImportError(
        ImportErrorCode.UNSAFE_ENTRY,
        "Unsafe ZIP content",
        "The ZIP contains an entry with an unsafe path: \"${display(name)}\" ($reason). For your safety the import was stopped and nothing was saved."
    )

    fun duplicateEntry(name: String) = ImportError(
        ImportErrorCode.DUPLICATE_ENTRY,
        "Conflicting ZIP content",
        "The ZIP contains the same path more than once or a file and folder with the same name: \"${display(name)}\". The import was stopped and nothing was saved."
    )

    fun noSettingsFile() = ImportError(
        ImportErrorCode.NO_SETTINGS_FILE,
        "Not an Android Studio project",
        "No settings.gradle or settings.gradle.kts was found. Zip the whole project folder (the one that contains settings.gradle and the app/ folder), not just the app/ folder or the src/ folder."
    )

    fun noBuildFile() = ImportError(
        ImportErrorCode.NO_BUILD_FILE,
        "Gradle build file missing",
        "No build.gradle or build.gradle.kts was found in the ZIP. An Android Studio project needs Gradle build files."
    )

    fun noAndroidModule() = ImportError(
        ImportErrorCode.NO_ANDROID_MODULE,
        "No Android module found",
        "No src/main/AndroidManifest.xml was found, so the ZIP does not seem to contain an Android app or library module."
    )

    fun noAppModule() = ImportError(
        ImportErrorCode.NO_APP_MODULE,
        "No app module found",
        "The project has Gradle files, but no application module (a module using the com.android.application plugin, usually named \"app\") could be identified."
    )

    fun insufficientStorage(requiredBytes: Long?, availableBytes: Long?): ImportError {
        val detail = if (requiredBytes != null && availableBytes != null) {
            " The import needs about ${formatBytes(requiredBytes)}, but only ${formatBytes(availableBytes)} is free."
        } else {
            ""
        }
        return ImportError(
            ImportErrorCode.INSUFFICIENT_STORAGE,
            "Not enough storage space",
            "There is not enough free space on the device to import this project.$detail Free up some space and try again."
        )
    }

    fun storage(detail: String?) = ImportError(
        ImportErrorCode.STORAGE_ERROR,
        "Storage error",
        "Reading or writing files failed." +
            (detail?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") +
            " Nothing was saved. Please try again."
    )

    fun unknown(detail: String?) = ImportError(
        ImportErrorCode.UNKNOWN,
        "Import failed",
        "An unexpected error occurred." +
            (detail?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "") +
            " Nothing was saved."
    )

    /** Shortens a ZIP entry name and replaces control characters so it is safe to show. */
    private fun display(name: String): String =
        name.take(80).map { if (it.isISOControl()) '?' else it }.joinToString("")
}

/** Maps any failure raised while reading, extracting or saving to a user-facing error. */
internal fun Throwable.toImportError(): ImportError = when (this) {
    is ImportException -> error
    is ZipException ->
        if (message?.contains("encrypt", ignoreCase = true) == true) {
            ImportErrors.encrypted()
        } else {
            ImportErrors.corrupt(message)
        }
    is EOFException -> ImportErrors.corrupt("the file ends unexpectedly")
    is FileNotFoundException -> ImportErrors.cannotOpen()
    is IOException ->
        if (message?.contains("ENOSPC", ignoreCase = true) == true ||
            message?.contains("No space left", ignoreCase = true) == true
        ) {
            ImportErrors.insufficientStorage(null, null)
        } else {
            ImportErrors.storage(message)
        }
    is SecurityException -> ImportErrors.cannotOpen()
    is IllegalArgumentException -> ImportErrors.corrupt("a file name inside the ZIP uses an unsupported encoding")
    else -> ImportErrors.unknown(message)
}
