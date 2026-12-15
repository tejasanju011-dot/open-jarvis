package com.openjarvis.bridge

/**
 * Pure JSON protocol helpers shared by the socket server and local JVM tests.
 */
internal object SocketProtocol {

    /** Reads at most maxLength characters, preventing unbounded line allocation. */
    fun readBoundedLine(reader: java.io.Reader, maxLength: Int): String? {
        require(maxLength > 0)
        val result = StringBuilder(minOf(maxLength, 256))
        while (true) {
            val next = reader.read()
            if (next == -1) return if (result.isEmpty()) null else result.toString()
            if (next == '\\n'.code) return result.toString().trimEnd('\\r')
            if (result.length >= maxLength) return null
            result.append(next.toChar())
        }
    }

    fun parseRequest(line: String): Pair<String, String>? {
        return try {
            val json = org.json.JSONObject(line)
            val command = json.optString("cmd", "")
            val requestId = json.optString("requestId", "")
            if (command.isBlank()) null else Pair(requestId, command)
        } catch (_: Exception) {
            null
        }
    }

    fun createErrorResponse(requestId: String, error: String): String {
        return """{"requestId":"${escapeJson(requestId)}","status":"error","result":"${escapeJson(error)}"}"""
    }

    fun escapeJson(value: String): String {
        return value
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
    }
}
