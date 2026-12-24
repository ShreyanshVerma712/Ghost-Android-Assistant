package com.ghost.assistant.settings

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.ghost.assistant.accessibility.GhostAccessibilityService

data class PermissionStatus(
    val overlayGranted: Boolean,
    val accessibilityEnabled: Boolean,
    val accessibilityConnected: Boolean,
    val microphoneGranted: Boolean,
    val notificationsGranted: Boolean
) {
    val readyForFloatingMascot: Boolean
        get() = overlayGranted

    val readyForAutonomousControl: Boolean
        get() = overlayGranted && (accessibilityEnabled || accessibilityConnected)
}

object PermissionHelper {

    fun getStatus(context: Context): PermissionStatus {
        val overlay = Settings.canDrawOverlays(context)
        val a11yEnabled = isAccessibilityServiceEnabled(context)
        val a11yConnected = GhostAccessibilityService.isConnected.value
        val mic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return PermissionStatus(
            overlayGranted = overlay,
            accessibilityEnabled = a11yEnabled,
            accessibilityConnected = a11yConnected,
            microphoneGranted = mic,
            notificationsGranted = notifications
        )
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expectedComponent = "${context.packageName}/${GhostAccessibilityService::class.java.name}"
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val enabledServices = manager
            ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .orEmpty()
        if (enabledServices.any {
                val info = it.resolveInfo?.serviceInfo ?: return@any false
                info.packageName == context.packageName && info.name == GhostAccessibilityService::class.java.name
            }
        ) {
            return true
        }
        val flat = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return flat.split(':').any { it.equals(expectedComponent, ignoreCase = true) }
    }

    fun createOverlaySettingsIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun createAccessibilitySettingsIntent(): Intent {
        return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun createAppDetailsIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
