package com.ghost.assistant.screen

data class ElementBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    val isValid: Boolean get() = width > 0 && height > 0
}

data class UiElement(
    val id: String,
    val className: String,
    val text: String,
    val contentDescription: String,
    val viewId: String,
    val hintText: String,
    val bounds: ElementBounds,
    val clickable: Boolean,
    val longClickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val checkable: Boolean,
    val checked: Boolean,
    val focused: Boolean,
    val selected: Boolean,
    val enabled: Boolean,
    val isPassword: Boolean,
    val packageName: String,
    val depth: Int
) {
    val shortClassName: String
        get() = className.substringAfterLast('.').ifBlank { "View" }

    val semanticLabel: String
        get() = when {
            isPassword -> "[password field]"
            text.isNotBlank() -> text.trim()
            contentDescription.isNotBlank() -> contentDescription.trim()
            hintText.isNotBlank() -> "hint:${hintText.trim()}"
            viewId.isNotBlank() -> viewId.substringAfterLast('/').replace('_', ' ')
            else -> shortClassName
        }

    val isInteractive: Boolean
        get() = clickable || longClickable || editable || scrollable || checkable

    fun toCompactLine(screenWidth: Int, screenHeight: Int): String {
        val flags = buildList {
            if (clickable) add("click")
            if (editable) add("edit")
            if (scrollable) add("scroll")
            if (checkable) add(if (checked) "checked" else "unchecked")
            if (focused) add("focused")
            if (selected) add("selected")
            if (isPassword) add("password")
            if (!enabled) add("disabled")
        }.joinToString(",")

        val nx = if (screenWidth > 0) (bounds.centerX * 1000) / screenWidth else 0
        val ny = if (screenHeight > 0) (bounds.centerY * 1000) / screenHeight else 0
        val label = semanticLabel.replace("\n", " ").take(80)
        val extraDesc = if (text.isNotBlank() && contentDescription.isNotBlank() && contentDescription != text) {
            " desc=\"${contentDescription.replace("\n", " ").take(45)}\""
        } else {
            ""
        }
        val rid = if (viewId.isNotBlank()) " rid=${viewId.substringAfterLast('/').take(32)}" else ""
        return "[$id] $shortClassName \"$label\"$extraDesc$rid {$flags} @($nx,$ny) [${bounds.left},${bounds.top},${bounds.right},${bounds.bottom}]"
    }
}

data class ScreenSnapshot(
    val timestampMs: Long,
    val packageName: String,
    val activityClassName: String,
    val screenWidth: Int,
    val screenHeight: Int,
    val elements: List<UiElement>,
    val keyboardVisible: Boolean = false,
    val screenshotBase64: String? = null,
    val screenshotMimeType: String = "image/jpeg",
    val screenHash: String = ""
) {
    val hasSensitivePasswordField: Boolean
        get() = elements.any { it.isPassword }

    fun findElementById(id: String): UiElement? {
        val normalized = id.trim().trimStart('[').trimEnd(']')
        return elements.firstOrNull { it.id.equals(normalized, ignoreCase = true) }
    }

    fun buildPromptDescription(maxElements: Int = 90): String {
        val sb = StringBuilder()
        sb.appendLine("Active package: ${packageName.ifBlank { "unknown" }}")
        if (activityClassName.isNotBlank()) {
            sb.appendLine("Window/Activity: $activityClassName")
        }
        sb.appendLine("Screen size: ${screenWidth}x${screenHeight} px (coordinates @(x,y) normalized 0..1000)")
        sb.appendLine("On-screen keyboard visible: $keyboardVisible")
        if (hasSensitivePasswordField) {
            sb.appendLine("SECURITY NOTICE: A password/credential field is visible. Do NOT type passwords or bypass authentication.")
        }
        sb.appendLine("Screenshot attached: ${screenshotBase64 != null}")
        sb.appendLine("Interactive & labeled UI elements (${elements.size} total, showing up to $maxElements):")
        if (elements.isEmpty()) {
            sb.appendLine("  (No accessible UI elements detected — rely on screenshot if attached.)")
        } else {
            elements.take(maxElements).forEach { elem ->
                sb.appendLine("  ${elem.toCompactLine(screenWidth, screenHeight)}")
            }
        }
        return sb.toString().trim()
    }
}
