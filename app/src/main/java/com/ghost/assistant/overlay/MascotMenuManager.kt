package com.ghost.assistant.overlay

/**
 * Manages the 7-item long-press mascot contextual menu and smart screen-side
 * placement so items never clip off the tablet edges.
 */
enum class MascotMenuAction(val id: String, val label: String) {
    AI_PROVIDERS("ai_providers", "AI Providers"),
    SETTINGS("settings", "Settings"),
    CHANGE_MASCOT("change_mascot", "Change Mascot"),
    APPEARANCE("appearance", "Appearance"),
    TASK_HISTORY("task_history", "Task History"),
    PAUSE_AGENT("pause_agent", "Pause Agent"),
    CLOSE_MENU("close_menu", "Close Menu")
}

data class MenuPlacement(
    val xPx: Int,
    val yPx: Int,
    val opensOnLeft: Boolean
)

class MascotMenuManager {

    fun getMenuItems(agentPaused: Boolean): List<MascotMenuAction> = listOf(
        MascotMenuAction.AI_PROVIDERS,
        MascotMenuAction.SETTINGS,
        MascotMenuAction.CHANGE_MASCOT,
        MascotMenuAction.APPEARANCE,
        MascotMenuAction.TASK_HISTORY,
        MascotMenuAction.PAUSE_AGENT,
        MascotMenuAction.CLOSE_MENU
    )

    fun labelFor(action: MascotMenuAction, agentPaused: Boolean): String {
        return if (action == MascotMenuAction.PAUSE_AGENT && agentPaused) {
            "Resume Agent"
        } else {
            action.label
        }
    }

    /**
     * Computes ideal anchor coordinates beside the mascot based on available
     * screen space and safe system insets.
     */
    fun computeMenuPlacement(
        droneX: Int,
        droneY: Int,
        droneSizePx: Int,
        menuWidthPx: Int,
        menuHeightPx: Int,
        screenWidthPx: Int,
        screenHeightPx: Int,
        topInsetPx: Int,
        bottomInsetPx: Int,
        gapPx: Int
    ): MenuPlacement {
        val centerX = droneX + droneSizePx / 2
        val opensOnLeft = centerX > screenWidthPx / 2

        val targetX = if (opensOnLeft) {
            (droneX - menuWidthPx - gapPx).coerceAtLeast(gapPx)
        } else {
            (droneX + droneSizePx + gapPx)
                .coerceAtMost((screenWidthPx - menuWidthPx - gapPx).coerceAtLeast(gapPx))
        }

        val centeredY = droneY + (droneSizePx - menuHeightPx) / 2
        val minY = topInsetPx + gapPx
        val maxY = (screenHeightPx - bottomInsetPx - menuHeightPx - gapPx).coerceAtLeast(minY)
        val targetY = centeredY.coerceIn(minY, maxY)

        return MenuPlacement(targetX, targetY, opensOnLeft)
    }
}
