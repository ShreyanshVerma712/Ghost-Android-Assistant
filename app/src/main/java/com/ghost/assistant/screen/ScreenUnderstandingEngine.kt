package com.ghost.assistant.screen

import com.ghost.assistant.settings.ScreenshotPolicy
import java.security.MessageDigest

/**
 * Pure Kotlin helper that evaluates whether a visual screenshot should accompany
 * the accessibility node tree, computes stable screen hashes for loop detection,
 * and caches the latest snapshot for semantic action resolution.
 */
class ScreenUnderstandingEngine {

    @Volatile
    var latestSnapshot: ScreenSnapshot? = null
        private set

    fun updateSnapshot(snapshot: ScreenSnapshot) {
        val computed = if (snapshot.screenHash.isBlank()) {
            snapshot.copy(screenHash = computeScreenHash(snapshot))
        } else {
            snapshot
        }
        latestSnapshot = computed
    }

    fun shouldCaptureScreenshot(
        policy: ScreenshotPolicy,
        snapshot: ScreenSnapshot,
        explicitlyRequested: Boolean,
        stagnantSteps: Int
    ): Boolean {
        if (snapshot.hasSensitivePasswordField) {
            // Never capture screenshots when a password field is on screen.
            return false
        }
        return when (policy) {
            ScreenshotPolicy.ACCESSIBILITY_ONLY -> false
            ScreenshotPolicy.ALWAYS -> true
            ScreenshotPolicy.SMART -> {
                if (explicitlyRequested) return true
                if (stagnantSteps >= 2) return true
                val interactiveCount = snapshot.elements.count { it.isInteractive }
                val labeledInteractive = snapshot.elements.count {
                    it.isInteractive && (it.text.isNotBlank() || it.contentDescription.isNotBlank())
                }
                val hasWebView = snapshot.elements.any {
                    it.className.contains("WebView", ignoreCase = true) ||
                        it.className.contains("SurfaceView", ignoreCase = true)
                }
                when {
                    snapshot.elements.size < 4 -> true
                    interactiveCount == 0 -> true
                    interactiveCount > 0 && labeledInteractive * 2 < interactiveCount -> true
                    hasWebView && labeledInteractive < 6 -> true
                    else -> false
                }
            }
        }
    }

    fun computeScreenHash(snapshot: ScreenSnapshot): String {
        val signature = buildString {
            append(snapshot.packageName)
            append('|')
            append(snapshot.activityClassName)
            append('|')
            append(snapshot.keyboardVisible)
            append('|')
            snapshot.elements.take(60).forEach { e ->
                append(e.shortClassName)
                append(':')
                append(e.text.take(24))
                append(':')
                append(e.contentDescription.take(20))
                append(':')
                append(e.bounds.left / 20)
                append(',')
                append(e.bounds.top / 20)
                append(';')
            }
        }
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(signature.toByteArray(Charsets.UTF_8))
            .take(6)
            .joinToString("") { "%02x".format(it) }
    }

    fun buildReadableSummary(snapshot: ScreenSnapshot): String {
        val texts = snapshot.elements
            .mapNotNull { e ->
                when {
                    e.isPassword -> null
                    e.text.isNotBlank() -> e.text.trim()
                    e.contentDescription.isNotBlank() -> e.contentDescription.trim()
                    else -> null
                }
            }
            .distinct()
            .take(40)
        return if (texts.isEmpty()) {
            "No readable text found on ${snapshot.packageName}."
        } else {
            "Screen (${snapshot.packageName}) contains: ${texts.joinToString(" | ")}"
        }
    }
}
