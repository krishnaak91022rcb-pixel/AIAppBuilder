package com.aiappbuilder.mobile.data.github

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

data class GhResponse(val code: Int, val headers: Map<String, String>, val body: String)

/** HTTP abstraction for GitHub so everything above it can be unit-tested without a network. Redirects are NOT followed. */
interface GitHubHttp {
    suspend fun request(method: String, url: String, headers: Map<String, String>, body: String? = null): GhResponse

    /** Streams a 200 response body into [dest] (max [maxBytes]). Redirects are NOT followed (code 302 + Location header is returned). */
    suspend fun download(url: String, headers: Map<String, String>, dest: File, maxBytes: Long): GhResponse
}

class OkHttpGitHubHttp : GitHubHttp {
    private val client = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false)
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS)
        .build()

    override suspend fun request(method: String, url: String, headers: Map<String, String>, body: String?): GhResponse =
        withContext(Dispatchers.IO) {
            requireHttps(url)
            val rb = body?.toRequestBody("application/json".toMediaType())
                ?: if (method in setOf("POST", "PUT", "PATCH")) "".toRequestBody(null) else null
            val req = Request.Builder().url(url).method(method, rb).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
            client.newCall(req).execute().use { r ->
                val text = r.body?.string() ?: ""
                if (text.length > MAX_TEXT) throw IOException("The response is too large")
                GhResponse(r.code, r.headers.toMultimap().mapKeys { it.key.lowercase() }.mapValues { it.value.first() }, text)
            }
        }

    override suspend fun download(url: String, headers: Map<String, String>, dest: File, maxBytes: Long): GhResponse =
        withContext(Dispatchers.IO) {
            requireHttps(url)
            val req = Request.Builder().url(url).get().apply { headers.forEach { (k, v) -> header(k, v) } }.build()
            client.newCall(req).execute().use { r ->
                val h = r.headers.toMultimap().mapKeys { it.key.lowercase() }.mapValues { it.value.first() }
                if (r.code == 200) {
                    val tmp = File(dest.parentFile, dest.name + ".part")
                    var total = 0L
                    try {
                        r.body!!.byteStream().use { input -> tmp.outputStream().use { out ->
                            val buf = ByteArray(32 * 1024)
                            while (true) {
                                val n = input.read(buf); if (n < 0) break
                                total += n
                                if (total > maxBytes) throw IOException("The download is too large")
                                out.write(buf, 0, n)
                            }
                        } }
                        if (!tmp.renameTo(dest)) { tmp.copyTo(dest, true); tmp.delete() }
                    } finally { tmp.delete() }
                    GhResponse(200, h, "")
                } else GhResponse(r.code, h, r.body?.string()?.take(MAX_TEXT.toInt()) ?: "")
            }
        }

    private fun requireHttps(url: String) { if (!url.startsWith("https://")) throw IOException("Only HTTPS connections are allowed") }
    private companion object { const val MAX_TEXT = 20L * 1024 * 1024 }
}
