package com.openjarvis.diagnostics

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Outbound-only, read-only diagnostics bridge. It never accepts remote commands.
 */
class RemoteDiagnosticsClient(
    private val baseUrl: String,
    private val bearerToken: String
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    fun testConnection(): Result<String> = runCatching {
        val request = Request.Builder()
            .url(endpoint("v1/health"))
            .header("Authorization", "Bearer $bearerToken")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("Bridge returned HTTP ${response.code}")
            response.body?.string() ?: error("Empty bridge response")
        }
    }

    fun uploadDiagnostics(bundle: String): Result<String> = runCatching {
        require(bundle.length <= MAX_BUNDLE_CHARS) { "Diagnostic bundle is too large" }
        val body = bundle.toRequestBody("text/plain; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(endpoint("v1/diagnostics"))
            .header("Authorization", "Bearer $bearerToken")
            .post(body)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("Bridge returned HTTP ${response.code}")
            response.body?.string() ?: "Diagnostics uploaded"
        }
    }

    fun createOneTimeShareLink(): Result<String> = runCatching {
        val request = Request.Builder()
            .url(endpoint("v1/diagnostics/share"))
            .header("Authorization", "Bearer $bearerToken")
            .post(ByteArray(0).toRequestBody(null))
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("Bridge returned HTTP ${response.code}")
            JSONObject(body).getString("shareUrl")
        }
    }

    private fun endpoint(path: String): String {
        val normalized = baseUrl.trim().trimEnd('/')
        require(normalized.startsWith("https://")) { "Use an HTTPS bridge URL" }
        return "$normalized/$path"
    }

    companion object {
        private const val MAX_BUNDLE_CHARS = 24000
    }
}
