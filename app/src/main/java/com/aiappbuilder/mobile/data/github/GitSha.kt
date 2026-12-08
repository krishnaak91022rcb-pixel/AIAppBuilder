package com.aiappbuilder.mobile.data.github

import java.security.MessageDigest

object GitSha {
    /** The SHA-1 git itself computes for a blob, used to skip files that did not change. */
    fun blob(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-1")
        md.update("blob ${bytes.size}\u0000".toByteArray(Charsets.UTF_8))
        md.update(bytes)
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
