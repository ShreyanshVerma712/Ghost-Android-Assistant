package com.ghost.assistant

import com.ghost.assistant.apps.AppMatcher
import com.ghost.assistant.apps.InstalledApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AppMatcherTest {

    private val apps = listOf(
        InstalledApp("YouTube", "com.google.android.youtube", ".HomeActivity"),
        InstalledApp("Chrome", "com.android.chrome", ".Main"),
        InstalledApp("Settings", "com.android.settings", ".Settings"),
        InstalledApp("WhatsApp", "com.whatsapp", ".Main"),
        InstalledApp("Spotify", "com.spotify.music", ".MainActivity"),
        InstalledApp("Files", "com.google.android.documentsui", ".FilesActivity")
    )

    @Test
    fun exactAndAliasMatching() {
        assertEquals("com.google.android.youtube", AppMatcher.search(apps, "YouTube", 1).firstOrNull()?.packageName)
        assertEquals("com.android.chrome", AppMatcher.search(apps, "browser", 1).firstOrNull()?.packageName)
        assertEquals("com.google.android.documentsui", AppMatcher.search(apps, "downloads", 1).firstOrNull()?.packageName)
        assertEquals("com.spotify.music", AppMatcher.search(apps, "music", 1).firstOrNull()?.packageName)
    }

    @Test
    fun typoToleranceAndNoMatch() {
        val typo = AppMatcher.search(apps, "Youtub", 1).firstOrNull()
        assertNotNull(typo)
        assertEquals("com.google.android.youtube", typo?.packageName)
        assertNull(AppMatcher.search(apps, "zzzznonexistent", 1).firstOrNull())
    }
}
