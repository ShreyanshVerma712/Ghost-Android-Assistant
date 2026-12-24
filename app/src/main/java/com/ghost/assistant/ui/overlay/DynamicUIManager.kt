package com.ghost.assistant.ui.overlay

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Dynamic overlay panel modes driven by real user interaction and assistant state.
 * Only the controls relevant to the current mode are rendered.
 */
enum class OverlayUiMode {
    HIDDEN,
    COMPACT_ASSISTANT,
    RADIAL_MENU,
    AI_PROVIDERS_DIALOG,
    CHANGE_MASCOT_DIALOG,
    APPEARANCE_DIALOG,
    TASK_HISTORY_DIALOG,
    QUICK_SETTINGS_DIALOG
}

/**
 * Coordinates transitions between compact assistant, long-press radial menu,
 * and floating glassmorphism configuration dialogs.
 */
class DynamicUIManager {

    private val _mode = MutableStateFlow(OverlayUiMode.HIDDEN)
    val mode: StateFlow<OverlayUiMode> = _mode.asStateFlow()

    val isAnyPanelOpen: Boolean
        get() = _mode.value != OverlayUiMode.HIDDEN

    fun toggleCompactAssistant() {
        _mode.value = if (_mode.value == OverlayUiMode.COMPACT_ASSISTANT) {
            OverlayUiMode.HIDDEN
        } else {
            OverlayUiMode.COMPACT_ASSISTANT
        }
    }

    fun toggleMenu() {
        _mode.value = if (_mode.value == OverlayUiMode.RADIAL_MENU) {
            OverlayUiMode.HIDDEN
        } else {
            OverlayUiMode.RADIAL_MENU
        }
    }

    fun showMode(nextMode: OverlayUiMode) {
        _mode.value = nextMode
    }

    fun closeAll() {
        _mode.value = OverlayUiMode.HIDDEN
    }
}
