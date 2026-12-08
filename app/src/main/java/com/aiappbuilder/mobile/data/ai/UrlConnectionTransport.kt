package com.aiappbuilder.mobile.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * HTTPS-only transport on top of HttpURLConnection (no extra dependency).
 * Cancelling the calling coroutine disconnects the socket, which aborts a blocked read immediately.
 */
class UrlConnectionTransport : HttpTransport {

    override suspend fun get(url: String, headers: Map<String, String>, readTimeoutMs: Int): HttpResponse =
        execute("GET", url, headers, null, readTimeoutMs)

    override suspend fun postJson(
        url: String,
        headers: Map<String, String>,
        body: String,
        readTimeoutMs: Int
    ): HttpResponse = execute("POST", url, headers, body, readTimeoutMs)

    private suspend fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
        readTimeoutMs: Int
    ): HttpResponse = withContext(Dispatchers.IO) {
        if (!url.startsWith("https://")) throw IOException("Only HTTPS connections are allowed")
        val connection = URL(url).openConnection() as HttpURLConnection
        coroutineScope {
            val watcher = launch {
                try {
                    awaitCancellation()
                } finally {
                    connection.disconnect()
                }
            }
            try {
                connection.requestMethod = method
                connection.connectTimeout = GeminiConfig.CONNECT_TIMEOUT_MS
                connection.readTimeout = readTimeoutMs
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
                if (body != null) {
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    connection.doOutput = true
                    connection.setFixedLengthStreamingMode(bytes.size)
                    connection.outputStream.use { it.write(bytes) }
                }
                val code = connection.responseCode
                val stream = if (code >= 400) connection.errorStream else connection.inputStream
                val text = if (stream == null) "" else stream.use { readLimited(it) }
                HttpResponse(code, text)
            } catch (e: IOException) {
                // A disconnect caused by cancellation surfaces as an IOException: report it as cancellation.
                currentCoroutineContext().ensureActive()
                throw e
            } finally {
                watcher.cancel()
                connection.disconnect()
            }
        }
    }

    private fun readLimited(input: java.io.InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > GeminiConfig.MAX_RESPONSE_BYTES) throw IOException("The response is too large")
            out.write(buffer, 0, n)
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }
}
