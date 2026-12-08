package com.aiappbuilder.mobile.data.github

import com.aiappbuilder.mobile.data.security.KeyValueStore
import com.aiappbuilder.mobile.data.security.SecretCipher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.IOException
import java.util.Base64

/**
 * GitHub sign-in using the OAuth DEVICE FLOW: the user approves in the system browser; only the public client ID is
 * needed. GitHub's web flow needs the client secret for the token exchange (PKCE is optional there and does not
 * remove that requirement), so it can't be used without shipping a secret in the APK. The token is stored encrypted.
 */
class GitHubAuth(
    private val http: GitHubHttp,
    private val cipher: SecretCipher,
    private val store: KeyValueStore,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val sleep: suspend (Long) -> Unit = { delay(it) }
) {
    private val _login = MutableStateFlow(store.getString(K_LOGIN))
    /** Login name of the connected account, or null. */
    val connectedLogin: StateFlow<String?> = _login.asStateFlow()

    var clientId: String
        get() = store.getString(K_CLIENT).orEmpty()
        set(v) { store.putString(K_CLIENT, v.trim()) }

    fun token(): String? {
        val enc = store.getString(K_TOKEN) ?: return null
        return try { String(cipher.decrypt(Base64.getDecoder().decode(enc)), Charsets.UTF_8) } catch (e: Exception) { clearLocal(); null }
    }

    fun saveToken(token: String, login: String) {
        store.putString(K_TOKEN, Base64.getEncoder().encodeToString(cipher.encrypt(token.toByteArray(Charsets.UTF_8))))
        store.putString(K_LOGIN, login)
        _login.value = login
    }

    /** Removes the token from this device. GitHub can't revoke it from here (that needs the client secret). */
    fun clearLocal() {
        store.remove(K_TOKEN); store.remove(K_LOGIN); _login.value = null
    }

    suspend fun start(scope: String = SCOPE): DeviceCode {
        if (clientId.isBlank()) throw GitHubException(GhErrorKind.VALIDATION, "Enter your GitHub OAuth App client ID first (Device Flow must be enabled for it).")
        val r = post("https://github.com/login/device/code", JSONObject().put("client_id", clientId).put("scope", scope))
        val j = parse(r)
        j.optString("error").takeIf { it.isNotEmpty() }?.let { throw fail(it, j) }
        return DeviceCode(j.getString("device_code"), j.getString("user_code"), j.optString("verification_uri", "https://github.com/login/device"),
            j.optInt("expires_in", 900), j.optInt("interval", 5).coerceAtLeast(1))
    }

    /** Polls until the user approves. Returns the access token. Cancel the coroutine to stop. */
    suspend fun awaitToken(code: DeviceCode): String {
        var interval = code.intervalSec
        val deadline = nowMillis() + code.expiresInSec * 1000L
        while (nowMillis() < deadline) {
            sleep(interval * 1000L)
            val j = parse(post("https://github.com/login/oauth/access_token", JSONObject()
                .put("client_id", clientId).put("device_code", code.deviceCode)
                .put("grant_type", "urn:ietf:params:oauth:grant-type:device_code")))
            val token = j.optString("access_token")
            if (token.isNotEmpty()) return token
            when (val err = j.optString("error")) {
                "authorization_pending" -> {}
                "slow_down" -> interval = j.optInt("interval", interval + 5)
                else -> throw fail(err, j)
            }
        }
        throw GitHubException(GhErrorKind.UNAUTHORIZED, "The code expired. Start again.")
    }

    private suspend fun post(url: String, body: JSONObject) = try {
        http.request("POST", url, mapOf("Accept" to "application/json", "Content-Type" to "application/json", "User-Agent" to UA), body.toString())
    } catch (e: IOException) { throw GitHubException(GhErrorKind.NETWORK, "No connection to GitHub.", cause = e) }

    private fun parse(r: GhResponse): JSONObject = try { JSONObject(r.body) } catch (e: Exception) {
        throw GitHubException(GhErrorKind.OTHER, "Unexpected response from GitHub (HTTP ${r.code}).", r.code)
    }

    private fun fail(err: String, j: JSONObject) = GitHubException(
        if (err == "access_denied") GhErrorKind.UNAUTHORIZED else GhErrorKind.OTHER,
        when (err) {
            "expired_token" -> "The code expired. Start again."
            "access_denied" -> "Sign-in was cancelled on GitHub."
            "device_flow_disabled" -> "Enable 'Device Flow' in your GitHub OAuth App settings."
            "incorrect_client_credentials" -> "The client ID is not valid."
            else -> j.optString("error_description").ifEmpty { "GitHub sign-in failed ($err)." }
        })

    companion object {
        const val SCOPE = "repo workflow"
        const val UA = "AIAppBuilder"
        private const val K_TOKEN = "github_token_enc"
        private const val K_LOGIN = "github_login"
        private const val K_CLIENT = "github_client_id"
    }
}
