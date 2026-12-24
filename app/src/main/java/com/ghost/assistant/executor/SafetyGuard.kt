package com.ghost.assistant.executor

import com.ghost.assistant.ai.ActionRiskLevel
import com.ghost.assistant.ai.AgentAction
import com.ghost.assistant.ai.AgentActionType
import com.ghost.assistant.screen.ScreenSnapshot
import com.ghost.assistant.screen.UiElement
import java.util.Locale

data class SafetyCheckResult(
    val requiresConfirmation: Boolean,
    val blocked: Boolean = false,
    val reason: String = ""
)

/**
 * Deterministic safety layer that inspects every AI-proposed action before execution.
 * Blocks password/biometric bypassing and requires user confirmation for sensitive actions
 * such as sending messages, making purchases, deleting files, or uninstalling apps.
 */
class SafetyGuard {

    private val sensitiveActionKeywords = listOf(
        "send", "pay ", "pay now", "purchase", "buy now", "place order", "checkout",
        "confirm order", "transfer", "wire", "delete", "remove permanently", "empty trash",
        "uninstall", "factory reset", "erase all", "format", "unsubscribe", "post now",
        "publish", "submit payment", "call "
    )

    private val blockedCredentialKeywords = listOf(
        "password", "passcode", "pin code", "otp", "verification code",
        "cvv", "card number", "biometric", "fingerprint", "face unlock"
    )

    fun evaluate(
        action: AgentAction,
        targetElement: UiElement?,
        snapshot: ScreenSnapshot,
        requireConfirmation: Boolean
    ): SafetyCheckResult {
        // Hard block: never attempt to type into password fields or bypass auth.
        if (action.type == AgentActionType.TYPE_TEXT && targetElement?.isPassword == true) {
            return SafetyCheckResult(
                requiresConfirmation = false,
                blocked = true,
                reason = "Blocked typing into a password field for your security. Please enter it manually."
            )
        }
        if (action.type == AgentActionType.TYPE_TEXT && snapshot.hasSensitivePasswordField) {
            val targetLabel = targetElement?.semanticLabel?.lowercase(Locale.ROOT).orEmpty()
            if (blockedCredentialKeywords.any { targetLabel.contains(it) }) {
                return SafetyCheckResult(
                    requiresConfirmation = false,
                    blocked = true,
                    reason = "Blocked entering credentials. Please authenticate manually."
                )
            }
        }

        // Terminal or read-only actions never need confirmation.
        if (action.type in READ_ONLY_OR_TERMINAL) {
            return SafetyCheckResult(requiresConfirmation = false)
        }

        if (!requireConfirmation) {
            return SafetyCheckResult(requiresConfirmation = false)
        }

        if (action.riskLevel == ActionRiskLevel.SENSITIVE) {
            return SafetyCheckResult(
                requiresConfirmation = true,
                reason = action.sensitiveReason?.takeIf { it.isNotBlank() }
                    ?: "GHOST flagged this action as potentially sensitive: ${action.description}"
            )
        }

        // Check target UI element label & action description deterministically.
        val combinedText = buildString {
            append(action.description)
            append(' ')
            targetElement?.let {
                append(it.text)
                append(' ')
                append(it.contentDescription)
                append(' ')
                append(it.viewId)
            }
        }.lowercase(Locale.ROOT)

        val matchedKeyword = sensitiveActionKeywords.firstOrNull { kw ->
            combinedText.contains(kw)
        }
        if (matchedKeyword != null && action.type in MUTATING_ACTIONS) {
            return SafetyCheckResult(
                requiresConfirmation = true,
                reason = "This looks like a sensitive action (\"${matchedKeyword.trim()}\"). Confirm to continue?"
            )
        }

        return SafetyCheckResult(requiresConfirmation = false)
    }

    companion object {
        private val READ_ONLY_OR_TERMINAL = setOf(
            AgentActionType.WAIT,
            AgentActionType.READ_SCREEN,
            AgentActionType.CAPTURE_SCREENSHOT,
            AgentActionType.ASK_USER,
            AgentActionType.DONE,
            AgentActionType.FAIL
        )

        private val MUTATING_ACTIONS = setOf(
            AgentActionType.CLICK_ELEMENT,
            AgentActionType.TAP,
            AgentActionType.LONG_PRESS,
            AgentActionType.TYPE_TEXT
        )
    }
}
