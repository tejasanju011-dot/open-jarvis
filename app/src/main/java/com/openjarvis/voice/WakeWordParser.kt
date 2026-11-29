package com.openjarvis.voice

/**
 * Parses final Vosk recognition results into a hands-free wake-word event.
 * Keeps wake-word matching deterministic and independently testable.
 */
data class WakeWordMatch(val command: String)

object WakeWordParser {
    private val pattern = Regex(
        "^\\s*(?:(?:hey|okay|ok)\\s+)?jarvis\\b(?:[\\s,.:;!?-]*(.*))?$",
        RegexOption.IGNORE_CASE
    )

    fun parse(recognizedText: String): WakeWordMatch? {
        val match = pattern.find(recognizedText.trim()) ?: return null
        return WakeWordMatch(match.groupValues.getOrNull(1).orEmpty().trim())
    }
}
