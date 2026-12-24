package com.ghost.assistant.planner

import com.ghost.assistant.ai.AgentAction
import com.ghost.assistant.ai.AgentActionType

/**
 * Pure Kotlin local fast-path router for unambiguous single-step commands.
 * Executes obvious navigation and app-launch commands immediately without
 * waiting on a remote LLM round-trip.
 */
object FastCommandRouter {

    private val chainedCommandMarkers = listOf(
        " and ", " then ", " after ", ",", ";", " search ", " play ", " find ",
        " type ", " write ", " send ", " message ", " call ", " enable ", " disable ",
        " turn on ", " turn off ", " click ", " tap ", " open first ", " visit "
    )

    private val openPrefixes = listOf("open ", "launch ", "start ")

    fun tryParse(rawInstruction: String): AgentAction? {
        val cleaned = rawInstruction
            .trim()
            .trimEnd('.', '!', '?')
            .replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty()) return null

        val lower = cleaned.lowercase()
        // Drop polite lead-ins like "please " or "can you "
        val normalized = lower
            .removePrefix("please ")
            .removePrefix("can you ")
            .removePrefix("could you ")
            .removePrefix("ghost ")
            .removePrefix("hey ghost ")
            .trim()

        if (normalized.isEmpty()) return null
        if (chainedCommandMarkers.any { normalized.contains(it) }) return null

        return when (normalized) {
            "back", "go back", "press back", "navigate back" ->
                AgentAction(type = AgentActionType.PRESS_BACK, description = "Pressed Back")

            "home", "go home", "press home", "home screen", "go to home" ->
                AgentAction(type = AgentActionType.PRESS_HOME, description = "Returned Home")

            "recents", "recent apps", "switch app", "switch apps", "app switcher", "overview" ->
                AgentAction(type = AgentActionType.SWITCH_APP, description = "Opened app switcher")

            "scroll down", "swipe down", "page down" ->
                AgentAction(type = AgentActionType.SCROLL, direction = "DOWN", description = "Scrolled down")

            "scroll up", "swipe up", "page up" ->
                AgentAction(type = AgentActionType.SCROLL, direction = "UP", description = "Scrolled up")

            "scroll left", "swipe left" ->
                AgentAction(type = AgentActionType.SCROLL, direction = "LEFT", description = "Scrolled left")

            "scroll right", "swipe right" ->
                AgentAction(type = AgentActionType.SCROLL, direction = "RIGHT", description = "Scrolled right")

            else -> {
                val prefix = openPrefixes.firstOrNull { normalized.startsWith(it) } ?: return null
                val appQuery = normalized
                    .removePrefix(prefix)
                    .removePrefix("the ")
                    .removeSuffix(" app")
                    .trim()
                if (appQuery.isEmpty() || appQuery.split(" ").size > 3) return null
                AgentAction(
                    type = AgentActionType.OPEN_APP,
                    appQuery = appQuery,
                    description = "Opening $appQuery"
                )
            }
        }
    }
}
