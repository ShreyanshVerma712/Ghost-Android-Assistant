package com.ghost.assistant.settings

import kotlinx.serialization.Serializable

@Serializable
enum class MascotAccent(val label: String, val primaryHex: Long, val secondaryHex: Long) {
    CYAN("Cyber Cyan", 0xFF38E8FF, 0xFF8B7CFF),
    VIOLET("Neon Violet", 0xFFA78BFA, 0xFF38BDF8),
    EMERALD("Pulse Emerald", 0xFF34D399, 0xFF22D3EE),
    AMBER("Solar Amber", 0xFFFBBF24, 0xFFF97316),
    ROSE("Prism Rose", 0xFFFB7185, 0xFFC084FC)
}

@Serializable
enum class ScreenshotPolicy(val label: String, val description: String) {
    SMART("Smart (Recommended)", "Capture a screenshot only when accessibility info is incomplete or requested."),
    ALWAYS("Always attach vision", "Include a compressed screenshot on every step for maximum visual accuracy."),
    ACCESSIBILITY_ONLY("Accessibility only", "Never send screenshots; rely solely on the UI accessibility tree.")
}

@Serializable
enum class MascotSize(val label: String, val dpSize: Int) {
    COMPACT("Compact", 60),
    MEDIUM("Standard", 74),
    LARGE("Tablet Large", 90)
}

@Serializable
data class GhostSettings(
    val selectedModel: String = DEFAULT_MODEL_ID,
    val customModelId: String = "",
    val maxSteps: Int = 15,
    val screenshotPolicy: ScreenshotPolicy = ScreenshotPolicy.SMART,
    val requireConfirmationForSensitive: Boolean = true,
    val autoRoamingEnabled: Boolean = true,
    val roamingSpeedMultiplier: Float = 1.0f,
    val mascotSize: MascotSize = MascotSize.MEDIUM,
    val mascotAccent: MascotAccent = MascotAccent.CYAN,
    val ttsEnabled: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val autoHideWhileTyping: Boolean = true,
    val saveTaskHistory: Boolean = true,
    val showClickIndicator: Boolean = true,
    val privacyConsentAccepted: Boolean = false
) {
    val activeModelId: String
        get() = customModelId.trim().ifEmpty { selectedModel.trim().ifEmpty { DEFAULT_MODEL_ID } }

    companion object {
        const val DEFAULT_MODEL_ID = "gemini-2.5-flash"
        val FALLBACK_MODELS = listOf(
            "gemini-2.5-flash",
            "gemini-2.5-pro",
            "gemini-2.0-flash"
        )
    }
}
