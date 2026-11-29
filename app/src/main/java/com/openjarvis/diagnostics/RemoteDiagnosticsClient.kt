package com.openjarvis.diagnostics

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Outbound-only, read-only diagnostics bridge for the Google Apps Script endpoint.
 * The permanent token is sent only in authenticated JSON POST bodies.
 * Public GET access is limited to a short-lived, single-use share token.
 * No remote commands or device-control operations are supported.
 */
class RemoteDiagnosticsClient(
    private val baseUrl: String,
    private val bearerToken: String
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun testConnection(): Result<String> = runCatching {
        postAction("health")
    }

    fun uploadDiagnostics(bundle: String): Result<String> = runCatching {
        require(bundle.toByteArray(Charsets.UTF_8).size <= MAX_BUNDLE_BYTES) {
            "Diagnostic bundle is too large"
        }
        postAction("upload", bundle)
    }

    fun createOneTimeShareLink(): Result<String> = runCatching {
        val response = JSONObject(postAction("createShare"))
        response.getString("shareUrl")
    }

    private fun postAction(action: String, report: String? = null): String {
        val payload = JSONObject()
            .put("action", action)
            .put("token", bearerToken)

        if (report != null) payload.put("body", report)

        val requestBody = payload.toString()
            .toRequestBody(JSON_MEDIA_TYPE)

        val request = Request.Builder()
            .url(webAppUrl())
            .post(requestBody)
            .header("Accept", "application/json")
            .build()

        client.newCall(request).execute().use { response ->
            val responseText = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("Google bridge returned HTTP ${response.code}: ${responseText.take(300)}")
            }

            val json = try {
                JSONObject(responseText)
            } catch (_: Exception) {
                error("Google bridge returned an unexpected response")
            }

            if (json.has("error")) {
                error("Google bridge: ${json.optString("error")}")
            }

            return responseText
        }
    }

    private fun webAppUrl(): String {
        val normalized = baseUrl.trim()
        require(normalized.startsWith("https://script.google.com/macros/s/") &&
            normalized.endsWith("/exec")) {
            "Enter the complete Google Apps Script Web App URL ending in /exec"
        }
        return normalized
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val MAX_BUNDLE_BYTES = 32 * 1024
    }
}
