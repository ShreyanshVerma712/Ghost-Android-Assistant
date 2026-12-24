package com.ghost.assistant

import com.ghost.assistant.screen.ElementBounds
import com.ghost.assistant.screen.ScreenSnapshot
import com.ghost.assistant.screen.ScreenUnderstandingEngine
import com.ghost.assistant.screen.UiElement
import com.ghost.assistant.settings.ScreenshotPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenUnderstandingEngineTest {

    private val engine = ScreenUnderstandingEngine()

    private fun element(id: String, text: String, className: String = "android.widget.Button", isPassword: Boolean = false) =
        UiElement(
            id = id,
            className = className,
            text = text,
            contentDescription = "",
            viewId = "",
            hintText = "",
            bounds = ElementBounds(0, 0, 100, 60),
            clickable = true,
            longClickable = false,
            editable = isPassword,
            scrollable = false,
            checkable = false,
            checked = false,
            focused = false,
            selected = false,
            enabled = true,
            isPassword = isPassword,
            packageName = "com.example",
            depth = 1
        )

    @Test
    fun suppressesScreenshotOnPasswordScreens() {
        val snap = ScreenSnapshot(
            timestampMs = 0L,
            packageName = "com.bank",
            activityClassName = ".Login",
            screenWidth = 1280,
            screenHeight = 800,
            elements = listOf(element("e1", "", isPassword = true))
        )
        assertFalse(engine.shouldCaptureScreenshot(ScreenshotPolicy.ALWAYS, snap, explicitlyRequested = true, stagnantSteps = 3))
    }

    @Test
    fun skipsScreenshotWhenTreeIsRichAndLabeled() {
        val rich = (1..8).map { element("e$it", "Item $it") }
        val snap = ScreenSnapshot(0L, "com.android.settings", ".Settings", 1280, 800, rich)
        assertFalse(engine.shouldCaptureScreenshot(ScreenshotPolicy.SMART, snap, explicitlyRequested = false, stagnantSteps = 0))
    }

    @Test
    fun capturesScreenshotOnSparseOrUnlabeledWebViewScreen() {
        val sparse = ScreenSnapshot(0L, "com.game", ".Main", 1280, 800, listOf(element("e1", "")))
        assertTrue(engine.shouldCaptureScreenshot(ScreenshotPolicy.SMART, sparse, explicitlyRequested = false, stagnantSteps = 0))

        val sparseWebView = ScreenSnapshot(
            0L, "com.android.chrome", ".Main", 1280, 800,
            (1..2).map { element("e$it", "Btn $it") } + element("e9", "Page", className = "android.webkit.WebView")
        )
        assertTrue(engine.shouldCaptureScreenshot(ScreenshotPolicy.SMART, sparseWebView, explicitlyRequested = false, stagnantSteps = 0))

        val richWebView = ScreenSnapshot(
            0L, "com.android.chrome", ".Main", 1280, 800,
            (1..6).map { element("e$it", "Btn $it") } + element("e9", "Page", className = "android.webkit.WebView")
        )
        assertFalse(engine.shouldCaptureScreenshot(ScreenshotPolicy.SMART, richWebView, explicitlyRequested = false, stagnantSteps = 0))
    }
}
