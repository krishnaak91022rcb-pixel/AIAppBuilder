package com.aiappbuilder.mobile.domain.model

/**
 * Safety limits applied to every imported ZIP. They protect the device from
 * ZIP bombs and from archives that would fill the app-private storage.
 */
object ZipLimits {
    /** Maximum size of the selected .zip file itself. */
    const val MAX_ZIP_BYTES: Long = 200L * 1024 * 1024

    /** Maximum total size of all files after extraction. */
    const val MAX_UNCOMPRESSED_BYTES: Long = 800L * 1024 * 1024

    /** Maximum size of a single extracted file. */
    const val MAX_ENTRY_BYTES: Long = 150L * 1024 * 1024

    /** Maximum number of entries (files + folders) in the archive. */
    const val MAX_ENTRIES: Int = 20_000

    const val MAX_PATH_LENGTH: Int = 512
    const val MAX_SEGMENT_LENGTH: Int = 255
    const val MAX_PATH_DEPTH: Int = 32

    /** Archives whose extracted size is more than this many times the ZIP size are rejected. */
    const val MAX_COMPRESSION_RATIO: Long = 200

    /** The ratio check only starts once this many bytes have been produced. */
    const val RATIO_CHECK_MIN_BYTES: Long = 50L * 1024 * 1024

    /** settings.gradle(.kts) may sit at most this many folders below the ZIP root (wrapper folders). */
    const val PROJECT_ROOT_SEARCH_DEPTH: Int = 2

    /** Extra free space that must remain after extraction. */
    const val STORAGE_SAFETY_MARGIN_BYTES: Long = 64L * 1024 * 1024
}
