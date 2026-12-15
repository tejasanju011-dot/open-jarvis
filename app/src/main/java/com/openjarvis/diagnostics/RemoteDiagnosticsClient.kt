package com.openjarvis.diagnostics

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Outbound-only client for the Cloudflare Worker in remote-bridge/worker.
 * The token is sent in the Authorization header and never in a URL or JSON body.
 * The bridge exposes diagnostics only; it cannot issue device commands.
 */
class RemoteDiagnosticsClient(
    private val baseUrl: String,
    private val bearerToken: String
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    fun testConnection(): Result<String> = runCatching {
        request("GET", "/v1/health")
    }

    fun uploadDiagnostics(bundle: String): Result<String> = runCatching {
        require(bundle.toByteArray(Charsets.UTF_8).size <= MAX_BUNDLE_BYTES) {
            "Diagnostic bundle is too large"
        }
        require(bundle.isNotBlank()) { "Diagnostic bundle cannot be empty" }
        request("POST", "/v1/diagnostics", bundle)
    }

    fun createOneTimeShareLink(): Result<String> = runCatching {
        val response = JSONObject(request("POST", "/v1/diagnostics/share"))
        response.getString("shareUrl")
    }

    private fun request(method: String, path: String, report: String? = null): String {
        require(bearerToken.isNotBlank()) { "Configure the diagnostics bridge token first" }
        val mediaType = "text/plain; charset=utf-8".toMediaType()
        val builder = Request.Builder()
            .url(workerBaseUrl() + path)
            .header("Accept", "application/json")
            .header("Authorization", "Bearer $bearerToken")

        when (method) {
            "GET" -> builder.get()
            "POST" -> builder.post((report ?: "").toRequestBody(mediaType))
            else -> error("Unsupported diagnostics request")
        }

        client.newCall(builder.build()).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("Diagnostics bridge returned HTTP ${response.code}: ${responseText.take(300)}")
            }
            val json = try {
                JSONObject(responseText)
            } catch (_: Exception) {
                error("Diagnostics bridge returned an unexpected response")
            }
            if (json.has("error")) {
                error("Diagnostics bridge: ${json.optString("error")}")
            }
            return responseText
        }
    }

    private fun workerBaseUrl(): String {
        val normalized = baseUrl.trim().trimEnd('/')
        val uri = try { URI(normalized) } catch (_: Exception) {
            error("Enter a valid HTTPS Cloudflare Worker URL")
        }
        require(uri.scheme == "https" && !uri.host.isNullOrBlank() &&
            uri.userInfo == null && uri.query == null && uri.fragment == null &&
            uri.path.isNullOrEmpty()) {
            "Enter the HTTPS Worker origin only, without a path, query, or fragment"
        }
        return normalized
    }

    companion object {
        private const val MAX_BUNDLE_BYTES = 32 * 1024
    }
}
