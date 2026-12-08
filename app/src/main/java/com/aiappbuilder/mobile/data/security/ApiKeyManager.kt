package com.aiappbuilder.mobile.data.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Base64

/** Non-secret view of the stored key. The full key is never part of this object. */
data class ApiKeyStatus(
    val configured: Boolean,
    /** Example: "AIza••••••••Xy9Z". */
    val maskedKey: String?,
    /** When the key last passed a real API request, or null if it was never verified. */
    val verifiedAtMillis: Long?
) {
    companion object {
        val NOT_CONFIGURED = ApiKeyStatus(configured = false, maskedKey = null, verifiedAtMillis = null)
    }
}

/**
 * Stores the Gemini API key ENCRYPTED (Android Keystore AES-GCM in the app). Only the ciphertext is persisted.
 * There is no logging in this class and the plain key is only handed out through [getKey].
 */
class ApiKeyManager(
    private val cipher: SecretCipher,
    private val store: KeyValueStore
) {
    private val _status = MutableStateFlow(readStatus())
    val status: StateFlow<ApiKeyStatus> = _status.asStateFlow()

    /** The plain key, or null when none is stored or it can no longer be decrypted (then it is discarded). */
    fun getKey(): String? {
        val encoded = store.getString(KEY_CIPHERTEXT) ?: return null
        return try {
            String(cipher.decrypt(Base64.getDecoder().decode(encoded)), Charsets.UTF_8)
        } catch (e: Exception) {
            // Keystore key lost / data corrupted (for example after a restore): treat as "not configured".
            clear()
            null
        }
    }

    /** Encrypts and stores [rawKey]. Returns false if the format is invalid or encryption failed. */
    fun saveKey(rawKey: String, verifiedAtMillis: Long? = null): Boolean {
        val key = normalize(rawKey)
        if (validateFormat(key) != null) return false
        return try {
            val encrypted = Base64.getEncoder().encodeToString(cipher.encrypt(key.toByteArray(Charsets.UTF_8)))
            store.putString(KEY_CIPHERTEXT, encrypted)
            store.putString(KEY_MASKED, mask(key))
            if (verifiedAtMillis != null) store.putLong(KEY_VERIFIED_AT, verifiedAtMillis) else store.remove(KEY_VERIFIED_AT)
            _status.value = readStatus()
            true
        } catch (e: Exception) {
            false
        }
    }

    fun markVerified(atMillis: Long) {
        if (store.getString(KEY_CIPHERTEXT) == null) return
        store.putLong(KEY_VERIFIED_AT, atMillis)
        _status.value = readStatus()
    }

    fun clear() {
        store.remove(KEY_CIPHERTEXT)
        store.remove(KEY_MASKED)
        store.remove(KEY_VERIFIED_AT)
        _status.value = ApiKeyStatus.NOT_CONFIGURED
    }

    private fun readStatus(): ApiKeyStatus {
        if (store.getString(KEY_CIPHERTEXT) == null) return ApiKeyStatus.NOT_CONFIGURED
        return ApiKeyStatus(
            configured = true,
            maskedKey = store.getString(KEY_MASKED),
            verifiedAtMillis = store.getLong(KEY_VERIFIED_AT)
        )
    }

    companion object {
        private const val KEY_CIPHERTEXT = "gemini_key_enc"
        private const val KEY_MASKED = "gemini_key_masked"
        private const val KEY_VERIFIED_AT = "gemini_key_verified_at"

        fun normalize(raw: String): String = raw.trim()

        /** Returns a user-facing problem, or null if the key looks usable. The real check is an API request. */
        fun validateFormat(key: String): String? {
            if (key.isEmpty()) return "Enter your Gemini API key."
            if (key.length < 20 || key.length > 256) return "This does not look like a Gemini API key (unexpected length)."
            if (key.any { it.isWhitespace() || it.code < 0x21 || it.code > 0x7E }) {
                return "The key contains spaces or invalid characters."
            }
            return null
        }

        /** Shows only the first four and last four characters. Short keys are hidden completely. */
        fun mask(key: String): String {
            if (key.length < 12) return "••••••••"
            return key.take(4) + "••••••••" + key.takeLast(4)
        }
    }
}
