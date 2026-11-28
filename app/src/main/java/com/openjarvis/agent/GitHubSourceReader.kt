package com.openjarvis.agent

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Read-only source importer for this public OpenJarvis repository.
 * It cannot write to GitHub and accepts only reviewable source/text files.
 */
class GitHubSourceReader {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun fetchSource(relativePath: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val path = validatePath(relativePath)
            val encodedPath = path.split("/").joinToString("/") { segment ->
                java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
            }
            val url = "https://api.github.com/repos/tejasanju011-dot/open-jarvis/contents/$encodedPath?ref=jarvis-repair"
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "OpenJarvis-SourceReader")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("GitHub source request failed (HTTP ${response.code}). Check the path or try again.")
                }
                val body = response.body?.string() ?: error("GitHub returned an empty response")
                require(body.length <= MAX_RESPONSE_CHARS) { "GitHub response is too large" }
                val json = org.json.JSONObject(body)
                require(json.optString("type") == "file") { "The selected GitHub path is not a file" }
                val encoded = json.optString("content").replace("\\n", "").trim()
                require(encoded.isNotBlank()) { "GitHub did not return file content" }
                val decoded = String(Base64.decode(encoded, Base64.DEFAULT), Charsets.UTF_8)
                require(decoded.isNotBlank()) { "The source file is empty" }
                require(decoded.length <= MAX_SOURCE_CHARS) { "Source file exceeds the 120,000 character safety limit" }
                decoded
            }
        }
    }

    private fun validatePath(value: String): String {
        val path = value.trim().replace('\\\\', '/')
        require(path.isNotBlank() && path.length <= 240) { "Enter a valid repository file path" }
        require(!path.startsWith("/") && !path.contains(":")) { "Absolute paths are not allowed" }
        val parts = path.split("/")
        require(parts.none { it.isBlank() || it == "." || it == ".." }) { "Unsafe repository path" }
        val extension = parts.last().substringAfterLast('.', "").lowercase()
        require(extension in ALLOWED_EXTENSIONS) { "Only Kotlin, Java and review text/config files can be imported" }
        val lower = path.lowercase()
        require(BLOCKED_PARTS.none { lower.contains(it) }) { "Protected project files cannot be imported into the self-code workflow" }
        return parts.joinToString("/")
    }

    companion object {
        private const val MAX_RESPONSE_CHARS = 250_000
        private const val MAX_SOURCE_CHARS = 120_000
        private val ALLOWED_EXTENSIONS = setOf("kt", "java", "md", "txt", "json")
        private val BLOCKED_PARTS = listOf(
            "manifest", "build.gradle", "settings.gradle", "gradle.properties",
            "local.properties", "proguard", "keystore", "secret", "credential",
            "apikey", "api_key", "token", "permission", "accessibility"
        )
    }
}
