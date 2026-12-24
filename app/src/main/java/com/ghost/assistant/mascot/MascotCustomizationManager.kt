package com.ghost.assistant.mascot

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.media.ToneGenerator
import com.ghost.assistant.settings.MascotAccent
import com.ghost.assistant.settings.MascotSize
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
enum class MascotCharacter(val label: String, val subtitle: String) {
    DRONE("Chibi Drone", "Hovering robot with visor & plasma thrusters"),
    GHOST_ORB("Spirit Orb", "Translucent glowing companion with expressive eyes"),
    RETRO_BOT("Desk Buddy", "Classic retro desktop monitor assistant")
}

@Serializable
enum class FloatingAnchor(val label: String) {
    FREE("Remember last"),
    LEFT_EDGE("Left edge"),
    RIGHT_EDGE("Right edge"),
    TOP_RIGHT("Top right"),
    BOTTOM_RIGHT("Bottom right")
}

@Serializable
data class MascotAppearance(
    val character: MascotCharacter = MascotCharacter.DRONE,
    val size: MascotSize = MascotSize.MEDIUM,
    val accent: MascotAccent = MascotAccent.CYAN,
    val opacity: Float = 1.0f,
    val animationSpeed: Float = 1.0f,
    val idleAnimationsEnabled: Boolean = true,
    val roamingEnabled: Boolean = true,
    val roamingSpeed: Float = 1.0f,
    val floatingAnchor: FloatingAnchor = FloatingAnchor.FREE,
    val soundEffectsEnabled: Boolean = false,
    val lastX: Float = -1f,
    val lastY: Float = -1f
)

/**
 * Manages persisted mascot customization, last floating screen position,
 * and optional lightweight UI sound effects.
 */
class MascotCustomizationManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _appearance = MutableStateFlow(load())
    val appearance: StateFlow<MascotAppearance> = _appearance.asStateFlow()

    private fun load(): MascotAppearance {
        val raw = prefs.getString(KEY_APPEARANCE, null) ?: return MascotAppearance()
        return runCatching { json.decodeFromString<MascotAppearance>(raw) }
            .getOrDefault(MascotAppearance())
    }

    fun update(transform: (MascotAppearance) -> MascotAppearance) {
        val raw = transform(_appearance.value)
        val clamped = raw.copy(
            opacity = raw.opacity.coerceIn(0.35f, 1.0f),
            animationSpeed = raw.animationSpeed.coerceIn(0.4f, 2.2f),
            roamingSpeed = raw.roamingSpeed.coerceIn(0.3f, 2.5f)
        )
        prefs.edit().putString(KEY_APPEARANCE, json.encodeToString(clamped)).apply()
        _appearance.value = clamped
    }

    fun saveLastPosition(x: Float, y: Float) {
        val current = _appearance.value
        val updated = current.copy(lastX = x, lastY = y)
        prefs.edit().putString(KEY_APPEARANCE, json.encodeToString(updated)).apply()
        _appearance.value = updated
    }

    fun computeInitialPosition(
        screenW: Int,
        screenH: Int,
        droneSizePx: Int,
        topInset: Int,
        bottomInset: Int
    ): Pair<Float, Float> {
        val a = _appearance.value
        val margin = 20f
        val maxX = (screenW - droneSizePx - margin).coerceAtLeast(margin)
        val maxY = (screenH - bottomInset - droneSizePx - margin).coerceAtLeast(topInset + margin)
        val minY = (topInset + margin).coerceAtLeast(margin)

        return when (a.floatingAnchor) {
            FloatingAnchor.LEFT_EDGE -> margin to (screenH * 0.36f).coerceIn(minY, maxY)
            FloatingAnchor.RIGHT_EDGE -> maxX to (screenH * 0.36f).coerceIn(minY, maxY)
            FloatingAnchor.TOP_RIGHT -> maxX to minY
            FloatingAnchor.BOTTOM_RIGHT -> maxX to maxY
            FloatingAnchor.FREE -> {
                if (a.lastX >= 0f && a.lastY >= 0f) {
                    a.lastX.coerceIn(margin, maxX) to a.lastY.coerceIn(minY, maxY)
                } else {
                    maxX to (screenH * 0.34f).coerceIn(minY, maxY)
                }
            }
        }
    }

    fun playUiSound(kind: SoundCue) {
        if (!_appearance.value.soundEffectsEnabled) return
        val toneType = when (kind) {
            SoundCue.TAP -> ToneGenerator.TONE_PROP_BEEP
            SoundCue.MENU_OPEN -> ToneGenerator.TONE_PROP_ACK
            SoundCue.SUCCESS -> ToneGenerator.TONE_PROP_BEEP2
            SoundCue.ERROR -> ToneGenerator.TONE_SUP_ERROR
        }
        runCatching {
            val tg = ToneGenerator(AudioManager.STREAM_SYSTEM, 35)
            tg.startTone(toneType, 65)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tg.release() }, 180L)
        }
    }

    fun reset() {
        prefs.edit().clear().apply()
        _appearance.value = MascotAppearance()
    }

    enum class SoundCue {
        TAP, MENU_OPEN, SUCCESS, ERROR
    }

    companion object {
        private const val PREFS_NAME = "ghost_mascot_customization"
        private const val KEY_APPEARANCE = "appearance_json"
    }
}
