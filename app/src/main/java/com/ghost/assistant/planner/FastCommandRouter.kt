package com.ghost.assistant.planner

import com.ghost.assistant.ai.AgentAction
import com.ghost.assistant.ai.AgentActionType
import java.net.URLEncoder

sealed class FastCommand {
    data class DirectAction(val action: AgentAction) : FastCommand()
    data class ClickByLabel(val label: String) : FastCommand()
    data class TypeText(val text: String, val submit: Boolean = false) : FastCommand()
    data class OpenUrl(
        val url: String,
        val preferredAppQuery: String? = null,
        val description: String
    ) : FastCommand()
}

/**
 * Pure Kotlin local fast-path router for common tablet commands.
 * Executes obvious navigation, app launches, YouTube/web searches, URL visits,
 * visible UI clicks, and text entry directly on-device with zero API latency.
 */
object FastCommandRouter {

    private val complexMarkers = listOf(
        " enable ", " disable ", " turn on ", " turn off ", " send ", " message ",
        " call ", " delete ", " uninstall ", " buy ", " purchase ", " pay ", " first result"
    )

    private val openPrefixes = listOf("open ", "launch ", "start ")
    private val clickPrefixes = listOf("click on ", "click ", "tap on ", "tap ", "press ")
    private val typePrefixes = listOf("type ", "enter ", "write ")

    private val wellKnownSites = mapOf(
        "google" to "https://www.google.com",
        "youtube" to "https://www.youtube.com",
        "github" to "https://github.com",
        "reddit" to "https://www.reddit.com",
        "wikipedia" to "https://www.wikipedia.org",
        "gmail" to "https://mail.google.com",
        "x" to "https://x.com",
        "twitter" to "https://x.com"
    )

    fun tryParse(rawInstruction: String): AgentAction? {
        return when (val cmd = tryParseCommand(rawInstruction)) {
            is FastCommand.DirectAction -> cmd.action
            else -> null
        }
    }

    fun tryParseCommand(rawInstruction: String): FastCommand? {
        val cleaned = rawInstruction
            .trim()
            .trimEnd('.', '!', '?')
            .replace(Regex("\\s+"), " ")
        if (cleaned.isEmpty()) return null

        val normalized = stripLeadIns(cleaned)
        val lower = normalized.lowercase()
        if (lower.isEmpty()) return null
        if (complexMarkers.any { " $lower ".contains(it) }) return null

        // 1. Instant global / scroll actions
        when (lower) {
            "back", "go back", "press back", "navigate back" ->
                return FastCommand.DirectAction(AgentAction(type = AgentActionType.PRESS_BACK, description = "Pressed Back"))

            "home", "go home", "press home", "home screen", "go to home" ->
                return FastCommand.DirectAction(AgentAction(type = AgentActionType.PRESS_HOME, description = "Returned Home"))

            "recents", "recent apps", "switch app", "switch apps", "app switcher", "overview" ->
                return FastCommand.DirectAction(AgentAction(type = AgentActionType.SWITCH_APP, description = "Opened app switcher"))

            "scroll down", "swipe down", "page down" ->
                return FastCommand.DirectAction(AgentAction(type = AgentActionType.SCROLL, direction = "DOWN", description = "Scrolled down"))

            "scroll up", "swipe up", "page up" ->
                return FastCommand.DirectAction(AgentAction(type = AgentActionType.SCROLL, direction = "UP", description = "Scrolled up"))

            "scroll left", "swipe left" ->
                return FastCommand.DirectAction(AgentAction(type = AgentActionType.SCROLL, direction = "LEFT", description = "Scrolled left"))

            "scroll right", "swipe right" ->
                return FastCommand.DirectAction(AgentAction(type = AgentActionType.SCROLL, direction = "RIGHT", description = "Scrolled right"))
        }

        // 2. YouTube search intents (zero API call)
        Regex("""^(?:open youtube and )?search(?: for)? (.+?) on youtube$""", RegexOption.IGNORE_CASE)
            .find(normalized)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { query ->
                return youtubeSearchCommand(query)
            }
        Regex("""^open youtube and search(?: for)? (.+)$""", RegexOption.IGNORE_CASE)
            .find(normalized)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { query ->
                return youtubeSearchCommand(query)
            }

        // 3. Browser / Google search intents (zero API call)
        Regex("""^open (chrome|browser|firefox|brave|edge) and search(?: for)? (.+)$""", RegexOption.IGNORE_CASE)
            .find(normalized)?.let { match ->
                val browser = match.groupValues[1]
                val query = match.groupValues[2].trim()
                if (query.isNotEmpty()) return googleSearchCommand(query, browser)
            }
        Regex("""^search(?: for)? (.+?) on (google|chrome)$""", RegexOption.IGNORE_CASE)
            .find(normalized)?.let { match ->
                val query = match.groupValues[1].trim()
                if (query.isNotEmpty()) return googleSearchCommand(query, "chrome")
            }
        Regex("""^(?:search(?: for)?|google) (.+)$""", RegexOption.IGNORE_CASE)
            .find(normalized)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { query ->
                return googleSearchCommand(query, "chrome")
            }

        // 4. Open browser & visit URL / well-known domain
        Regex("""^open (chrome|browser|firefox|brave|edge) and (?:visit|go to|open) (.+)$""", RegexOption.IGNORE_CASE)
            .find(normalized)?.let { match ->
                val browser = match.groupValues[1]
                val url = resolveUrl(match.groupValues[2])
                if (url != null) {
                    return FastCommand.OpenUrl(url = url, preferredAppQuery = browser, description = "Opening ${match.groupValues[2].trim()}")
                }
            }
        Regex("""^(?:visit|go to) ([a-zA-Z0-9.-]+\.[a-zA-Z]{2,}(?:/\S*)?)$""", RegexOption.IGNORE_CASE)
            .find(normalized)?.let { match ->
                val url = resolveUrl(match.groupValues[1])
                if (url != null) {
                    return FastCommand.OpenUrl(url = url, preferredAppQuery = "chrome", description = "Opening ${match.groupValues[1]}")
                }
            }

        // 5. Reject remaining chained multi-step instructions for AI planner
        if (lower.contains(" and ") || lower.contains(" then ") || lower.contains(",") || lower.contains(";")) {
            return null
        }

        // 6. Direct typing into focused/visible editable field
        typePrefixes.firstOrNull { lower.startsWith(it) }?.let { prefix ->
            val text = normalized.substring(prefix.length).trim()
            if (text.isNotEmpty()) {
                return FastCommand.TypeText(text = text, submit = false)
            }
        }

        // 7. Direct click/tap matching visible UI element label on screen
        clickPrefixes.firstOrNull { lower.startsWith(it) }?.let { prefix ->
            val label = normalized.substring(prefix.length)
                .removePrefix("the ")
                .removeSuffix(" button")
                .removeSuffix(" icon")
                .trim()
            if (label.isNotEmpty() && label.split(" ").size <= 5) {
                return FastCommand.ClickByLabel(label)
            }
        }

        // 8. Direct app launch
        val openPrefix = openPrefixes.firstOrNull { lower.startsWith(it) } ?: return null
        val appQuery = lower
            .removePrefix(openPrefix)
            .removePrefix("the ")
            .removeSuffix(" app")
            .trim()
        if (appQuery.isEmpty() || appQuery.split(" ").size > 3) return null
        if (appQuery.contains("find ") || appQuery.contains("play ")) return null
        return FastCommand.DirectAction(
            AgentAction(
                type = AgentActionType.OPEN_APP,
                appQuery = appQuery,
                description = "Opening $appQuery"
            )
        )
    }

    private fun stripLeadIns(text: String): String {
        var result = text.trim()
        val prefixes = listOf("hey ghost ", "ghost ", "please ", "can you ", "could you ")
        var changed = true
        while (changed) {
            changed = false
            val lower = result.lowercase()
            for (p in prefixes) {
                if (lower.startsWith(p)) {
                    result = result.substring(p.length).trim()
                    changed = true
                    break
                }
            }
        }
        return result
    }

    private fun youtubeSearchCommand(query: String): FastCommand.OpenUrl {
        val encoded = URLEncoder.encode(query, "UTF-8")
        return FastCommand.OpenUrl(
            url = "https://www.youtube.com/results?search_query=$encoded",
            preferredAppQuery = "youtube",
            description = "Searching YouTube for \"$query\""
        )
    }

    private fun googleSearchCommand(query: String, browser: String): FastCommand.OpenUrl {
        val encoded = URLEncoder.encode(query, "UTF-8")
        return FastCommand.OpenUrl(
            url = "https://www.google.com/search?q=$encoded",
            preferredAppQuery = browser,
            description = "Searching for \"$query\""
        )
    }

    private fun resolveUrl(rawTarget: String): String? {
        val cleaned = rawTarget.trim().trimEnd('.', ',')
        if (cleaned.isEmpty()) return null
        val lower = cleaned.lowercase()
        wellKnownSites[lower]?.let { return it }
        if (cleaned.startsWith("http://", ignoreCase = true) ||
            cleaned.startsWith("https://", ignoreCase = true)
        ) {
            return cleaned
        }
        if (Regex("""^[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}(?:/\S*)?$""").matches(cleaned)) {
            return "https://$cleaned"
        }
        return null
    }
}
