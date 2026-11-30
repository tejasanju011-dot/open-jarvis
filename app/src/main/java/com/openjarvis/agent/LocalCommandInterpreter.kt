package com.openjarvis.agent

/**
 * Parses a deliberately small set of unambiguous device commands.
 * A null result means the command is not supported locally and may be sent to the AI provider.
 */
object LocalCommandInterpreter {
    private val openAppPattern = Regex(
        """^(?:please\\s+)?(?:open|launch|start|go\\s+to)\\s+([a-z0-9][a-z0-9 ._+&-]{0,49})$""",
        RegexOption.IGNORE_CASE
    )

    fun parse(command: String): List<Action>? {
        val normalized = command.trim().lowercase()
            .replace(Regex("""[.!?]+$"""), "")
            .replace(Regex("""\\s+"""), " ")
        if (normalized.isBlank()) return null

        return when (normalized) {
            "back", "go back", "press back", "navigate back" ->
                listOf(Action(Action.PRESS_BACK))
            "home", "go home", "go to home", "home screen", "go to home screen",
            "press home", "show home screen" ->
                listOf(Action(Action.PRESS_HOME))
            "recents", "recent apps", "show recent apps", "open recents",
            "press recents" ->
                listOf(Action(Action.PRESS_RECENTS))
            "settings", "open settings", "launch settings", "start settings",
            "go to settings", "open android settings" ->
                listOf(Action(Action.OPEN_APP, label = "Settings"))
            else -> {
                val match = openAppPattern.matchEntire(normalized) ?: return null
                val label = match.groupValues[1].trim()
                if (label.isBlank() || label in setOf("home", "back", "recents", "settings")) {
                    return null
                }
                listOf(Action(Action.OPEN_APP, label = label))
            }
        }
    }
}
