package com.ghost.assistant.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ghost.assistant.mascot.FloatingAnchor
import com.ghost.assistant.mascot.MascotCharacter
import com.ghost.assistant.mascot.RobotDroneView
import com.ghost.assistant.settings.PermissionHelper
import com.ghost.assistant.ui.overlay.ProviderConfigDialog
import com.ghost.assistant.ui.theme.GhostTheme
import com.ghost.assistant.ui.theme.GlassCard
import com.ghost.assistant.ui.theme.LocalGhostPalette
import com.ghost.assistant.ui.theme.StatusPill
import java.util.Locale

/**
 * Companion Control Center & Settings activity for GHOST.
 * Primary interaction stays on the floating customizable mascot overlay.
 */
class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val requestMicOnOpen = intent?.getBooleanExtra(EXTRA_REQUEST_MIC, false) == true

        setContent {
            val appearance by viewModel.appearance.collectAsState()
            GhostTheme(accent = appearance.accent) {
                GhostControlCenterScreen(
                    viewModel = viewModel,
                    requestMicOnOpen = requestMicOnOpen
                )
            }
        }
    }

    companion object {
        const val EXTRA_REQUEST_MIC = "com.ghost.assistant.EXTRA_REQUEST_MIC"
    }
}

@Composable
private fun GhostControlCenterScreen(
    viewModel: MainViewModel,
    requestMicOnOpen: Boolean
) {
    val context = LocalContext.current
    val palette = LocalGhostPalette.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by viewModel.settings.collectAsState()
    val appearance by viewModel.appearance.collectAsState()
    val providerConfigs by viewModel.providerConfigs.collectAsState()
    val activeProviderId by viewModel.activeProviderId.collectAsState()
    val configuredCredentialIds by viewModel.configuredCredentialIds.collectAsState()
    val encryptedStorageAvailable by viewModel.encryptedStorageAvailable.collectAsState()
    val permissions by viewModel.permissions.collectAsState()
    val overlayRunning by viewModel.overlayRunning.collectAsState()
    val a11yConnected by viewModel.accessibilityConnected.collectAsState()
    val apps by viewModel.installedApps.collectAsState()
    val taskState by viewModel.taskUiState.collectAsState()
    val agentPaused by viewModel.agentPaused.collectAsState()
    val previewState by viewModel.previewState.collectAsState()
    val historyEntries by viewModel.historyEntries.collectAsState()

    val activeConfig = providerConfigs.firstOrNull { it.providerId == activeProviderId }
        ?: providerConfigs.first()

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.refreshPermissions() }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.refreshPermissions() }

    LaunchedEffect(requestMicOnOpen) {
        if (requestMicOnOpen) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        palette.primary.copy(alpha = 0.14f),
                        Color(0xFF0A1020),
                        Color(0xFF060911)
                    ),
                    radius = 1200f
                )
            )
            .safeDrawingPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero Companion Card
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 26.dp,
                borderColor = palette.primary.copy(alpha = 0.42f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { viewModel.cyclePreviewState() }
                    ) {
                        AndroidView(
                            factory = { ctx -> RobotDroneView(ctx) },
                            update = { drone ->
                                drone.character = appearance.character
                                drone.mascotState = if (taskState.isRunning || agentPaused) taskState.mascotState else previewState
                                drone.primaryAccentColor = appearance.accent.primaryHex.toInt()
                                drone.secondaryAccentColor = appearance.accent.secondaryHex.toInt()
                                drone.animationSpeedMultiplier = appearance.animationSpeed
                                drone.idleAnimationsEnabled = appearance.idleAnimationsEnabled
                                drone.mascotAlpha = appearance.opacity
                            },
                            modifier = Modifier.size(106.dp)
                        )
                        Text(
                            text = "${appearance.character.label} · tap to preview",
                            color = palette.textMuted,
                            fontSize = 10.sp
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "GHOST",
                            color = palette.textPrimary,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 2.sp
                        )
                        Text(
                            text = "Active AI: ${activeConfig.displayName} (${activeConfig.activeModelId.ifBlank { "select model" }})",
                            color = palette.textMuted,
                            fontSize = 12.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusPill(
                                label = if (overlayRunning) "Floating" else "Hidden",
                                color = if (overlayRunning) palette.success else palette.textMuted
                            )
                            StatusPill(
                                label = if (a11yConnected) "Eyes Active" else "No A11y",
                                color = if (a11yConnected) palette.primary else palette.warning
                            )
                            if (agentPaused) {
                                StatusPill(label = "Paused", color = palette.warning)
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    if (!permissions.overlayGranted) {
                                        context.startActivity(PermissionHelper.createOverlaySettingsIntent(context))
                                    } else {
                                        viewModel.toggleOverlay()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (overlayRunning) Color(0xFF283548) else palette.primary
                                ),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(
                                    imageVector = if (overlayRunning) Icons.Rounded.VisibilityOff else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = if (overlayRunning) palette.textPrimary else Color(0xFF04101A),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        !permissions.overlayGranted -> "Enable Overlay"
                                        overlayRunning -> "Hide GHOST"
                                        else -> "Summon GHOST"
                                    },
                                    color = if (overlayRunning) palette.textPrimary else Color(0xFF04101A),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }

                            OutlinedButton(onClick = { viewModel.togglePauseAgent() }) {
                                Icon(
                                    imageVector = if (agentPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                    contentDescription = null,
                                    tint = palette.warning,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(if (agentPaused) "Resume" else "Pause", color = palette.warning, fontSize = 12.sp)
                            }

                            if (taskState.isRunning) {
                                OutlinedButton(onClick = { viewModel.stopActiveTask() }) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, tint = palette.danger, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Stop", color = palette.danger, fontSize = 12.sp)
                                }
                            }
                        }
                        Text(
                            text = "Tip: Tap mascot for voice control (tap mic again to turn off) · Long-press for 7-item menu",
                            color = palette.textMuted.copy(alpha = 0.85f),
                            fontSize = 10.sp
                        )
                    }
                }
            }

            PermissionsSection(
                permissions = permissions,
                installedAppCount = apps.size,
                onRequestOverlay = { context.startActivity(PermissionHelper.createOverlaySettingsIntent(context)) },
                onRequestAccessibility = { context.startActivity(PermissionHelper.createAccessibilitySettingsIntent()) },
                onRequestMicrophone = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                onRequestNotifications = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onRefreshApps = { viewModel.refreshInstalledApps() }
            )

            // Multi-Provider AI Configuration (same live dialog component as the overlay menu)
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                ProviderConfigDialog(
                    accent = appearance.accent,
                    configs = providerConfigs,
                    activeProviderId = activeProviderId,
                    configuredCredentialIds = configuredCredentialIds,
                    providerManager = viewModel.providerManager,
                    showCloseControls = false
                )
            }

            // Security note about local encrypted API keys
            Surface(
                color = Color(0x24FBBF24),
                border = BorderStroke(1.dp, palette.warning.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (encryptedStorageAvailable) {
                        "Credential security: All provider API keys are encrypted on-device with Android Keystore (EncryptedSharedPreferences) and never logged or shown in full after saving. Even encrypted local storage carries risk on rooted devices — prefer keys with spending/quota limits."
                    } else {
                        "Warning: Android Keystore EncryptedSharedPreferences is unavailable on this device. Saving API keys is disabled for security."
                    },
                    color = palette.warning,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(12.dp)
                )
            }

            // Mascot Character & Appearance Quick Card
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Mascot Character & Appearance", color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MascotCharacter.entries.forEach { ch ->
                            val selected = appearance.character == ch
                            Surface(
                                color = if (selected) palette.primary.copy(alpha = 0.22f) else Color(0x281E293B),
                                border = BorderStroke(1.dp, if (selected) palette.primary else palette.glassBorder),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { viewModel.updateAppearance { it.copy(character = ch) } }
                            ) {
                                Text(
                                    text = ch.label,
                                    color = if (selected) palette.primary else palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                                )
                            }
                        }
                    }

                    Text("Opacity: ${(appearance.opacity * 100).toInt()}%", color = palette.textMuted, fontSize = 12.sp)
                    Slider(
                        value = appearance.opacity,
                        onValueChange = { v -> viewModel.updateAppearance { it.copy(opacity = v) } },
                        valueRange = 0.35f..1.0f,
                        colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary)
                    )

                    Text("Animation speed: ${String.format(Locale.US, "%.1fx", appearance.animationSpeed)}", color = palette.textMuted, fontSize = 12.sp)
                    Slider(
                        value = appearance.animationSpeed,
                        onValueChange = { v -> viewModel.updateAppearance { it.copy(animationSpeed = v) } },
                        valueRange = 0.4f..2.2f,
                        colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary)
                    )

                    Text("Floating anchor", color = palette.textMuted, fontSize = 12.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FloatingAnchor.entries.forEach { anchor ->
                            val selected = appearance.floatingAnchor == anchor
                            Surface(
                                color = if (selected) palette.primary.copy(alpha = 0.22f) else Color(0x281E293B),
                                border = BorderStroke(1.dp, if (selected) palette.primary else palette.glassBorder),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.clickable { viewModel.updateAppearance { it.copy(floatingAnchor = anchor) } }
                            ) {
                                Text(anchor.label, color = if (selected) palette.primary else palette.textPrimary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                            }
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Idle animations", color = palette.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Switch(
                            checked = appearance.idleAnimationsEnabled,
                            onCheckedChange = { v -> viewModel.updateAppearance { it.copy(idleAnimationsEnabled = v) } },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF04101A), checkedTrackColor = palette.primary)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Sound effects", color = palette.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Switch(
                            checked = appearance.soundEffectsEnabled,
                            onCheckedChange = { v -> viewModel.updateAppearance { it.copy(soundEffectsEnabled = v) } },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF04101A), checkedTrackColor = palette.primary)
                        )
                    }
                }
            }

            MascotAndAutomationSection(
                settings = settings,
                onSelectAccent = viewModel::setAccent,
                onSelectSize = viewModel::setMascotSize,
                onRoamingChanged = viewModel::setRoamingEnabled,
                onRoamingSpeedChanged = viewModel::setRoamingSpeed,
                onAutoHideTypingChanged = viewModel::setAutoHideWhileTyping,
                onTtsChanged = viewModel::setTtsEnabled,
                onHapticChanged = viewModel::setHapticEnabled,
                onClickIndicatorChanged = viewModel::setShowClickIndicator,
                onScreenshotPolicyChanged = viewModel::setScreenshotPolicy,
                onMaxStepsChanged = viewModel::setMaxSteps,
                onRequireConfirmationChanged = viewModel::setRequireConfirmation,
                onSaveHistoryChanged = viewModel::setSaveHistory
            )

            TaskHistoryAndPrivacySection(
                entries = historyEntries,
                onClearHistory = viewModel::clearHistory,
                onWipeAllData = viewModel::wipeAllData
            )

            Spacer(Modifier.height(16.dp))
        }
    }
}
