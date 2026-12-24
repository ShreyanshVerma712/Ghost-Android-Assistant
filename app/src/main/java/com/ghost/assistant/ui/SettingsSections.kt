package com.ghost.assistant.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghost.assistant.memory.TaskHistoryEntry
import com.ghost.assistant.memory.TaskStatus
import com.ghost.assistant.settings.GhostSettings
import com.ghost.assistant.settings.MascotAccent
import com.ghost.assistant.settings.MascotSize
import com.ghost.assistant.settings.PermissionStatus
import com.ghost.assistant.settings.ScreenshotPolicy
import com.ghost.assistant.ui.theme.GlassCard
import com.ghost.assistant.ui.theme.LocalGhostPalette
import com.ghost.assistant.ui.theme.StatusPill
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PermissionsSection(
    permissions: PermissionStatus,
    installedAppCount: Int,
    onRequestOverlay: () -> Unit,
    onRequestAccessibility: () -> Unit,
    onRequestMicrophone: () -> Unit,
    onRequestNotifications: () -> Unit,
    onRefreshApps: () -> Unit
) {
    val palette = LocalGhostPalette.current
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Permissions & System Access",
                color = palette.textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            PermissionRow(
                title = "Floating Overlay",
                description = "Required so the GHOST robot drone can float above other tablet apps.",
                granted = permissions.overlayGranted,
                actionLabel = "Grant",
                onAction = onRequestOverlay
            )
            PermissionRow(
                title = "Accessibility Service",
                description = "Reads visible UI nodes, captures temporary task screenshots on demand, and performs taps, scrolls, or typing you request.",
                granted = permissions.accessibilityConnected || permissions.accessibilityEnabled,
                statusText = when {
                    permissions.accessibilityConnected -> "Active"
                    permissions.accessibilityEnabled -> "Enabled (starting)"
                    else -> "Off"
                },
                actionLabel = "Open",
                onAction = onRequestAccessibility
            )
            PermissionRow(
                title = "Microphone (On Demand)",
                description = "Used only when you tap the mic button inside GHOST's floating popup.",
                granted = permissions.microphoneGranted,
                actionLabel = "Allow",
                onAction = onRequestMicrophone
            )
            PermissionRow(
                title = "Notifications",
                description = "Displays the quick Stop Task control while GHOST is floating.",
                granted = permissions.notificationsGranted,
                actionLabel = "Allow",
                onAction = onRequestNotifications
            )
            Surface(
                color = Color(0x331E293B),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Apps,
                        contentDescription = null,
                        tint = palette.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "$installedAppCount launchable apps indexed",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onRefreshApps, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh app registry",
                            tint = palette.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    description: String,
    granted: Boolean,
    statusText: String = if (granted) "Granted" else "Needed",
    actionLabel: String,
    onAction: () -> Unit
) {
    val palette = LocalGhostPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
            contentDescription = null,
            tint = if (granted) palette.success else palette.warning,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                StatusPill(
                    label = statusText,
                    color = if (granted) palette.success else palette.warning
                )
            }
            Text(description, color = palette.textMuted, fontSize = 12.sp)
        }
        if (!granted) {
            OutlinedButton(
                onClick = onAction,
                border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.7f))
            ) {
                Text(actionLabel, color = palette.primary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
fun GeminiSetupSection(
    settings: GhostSettings,
    hasApiKey: Boolean,
    encryptedStorageAvailable: Boolean,
    cachedModels: List<String>,
    apiBusy: Boolean,
    feedback: ApiActionFeedback?,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onFetchModels: (String?) -> Unit,
    onTestConnection: (String?) -> Unit,
    onSelectModel: (String) -> Unit,
    onCustomModelChange: (String) -> Unit
) {
    val palette = LocalGhostPalette.current
    var apiKeyInput by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Key, contentDescription = null, tint = palette.primary)
                Text(
                    text = "Gemini API & Model Selection",
                    color = palette.textPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                StatusPill(
                    label = if (hasApiKey) "Key Saved" else "Not Set",
                    color = if (hasApiKey) palette.success else palette.warning
                )
            }

            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                label = { Text(if (hasApiKey) "Replace Gemini API Key" else "Enter Gemini API Key") },
                placeholder = { Text("AIza...", color = palette.textMuted) },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showKey = !showKey }) {
                        Icon(
                            imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "Toggle key visibility",
                            tint = palette.textMuted
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.primary,
                    unfocusedBorderColor = palette.glassBorder,
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary
                )
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (apiKeyInput.isNotBlank()) {
                            onSaveApiKey(apiKeyInput)
                            apiKeyInput = ""
                        }
                    },
                    enabled = apiKeyInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary)
                ) {
                    Text("Save Key", color = Color(0xFF04101A), fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { onFetchModels(apiKeyInput.ifBlank { null }) },
                    enabled = !apiBusy && (hasApiKey || apiKeyInput.isNotBlank())
                ) {
                    Text("Fetch Models", color = palette.textPrimary)
                }
                OutlinedButton(
                    onClick = { onTestConnection(apiKeyInput.ifBlank { null }) },
                    enabled = !apiBusy && (hasApiKey || apiKeyInput.isNotBlank())
                ) {
                    Text("Test", color = palette.primary)
                }
                if (hasApiKey) {
                    IconButton(onClick = onClearApiKey) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Remove key", tint = palette.danger)
                    }
                }
            }

            if (apiBusy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.primary)
                    Text("Contacting Gemini API...", color = palette.textMuted, fontSize = 12.sp)
                }
            }

            feedback?.let { fb ->
                Text(
                    text = fb.message,
                    color = if (fb.isError) palette.danger else palette.success,
                    fontSize = 12.sp
                )
            }

            Text("Model presets", color = palette.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                cachedModels.forEach { modelId ->
                    val selected = settings.customModelId.isBlank() && settings.selectedModel == modelId
                    Surface(
                        color = if (selected) palette.primary.copy(alpha = 0.22f) else Color(0x281E293B),
                        border = BorderStroke(1.dp, if (selected) palette.primary else palette.glassBorder),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.clickable { onSelectModel(modelId) }
                    ) {
                        Text(
                            text = modelId,
                            color = if (selected) palette.primary else palette.textPrimary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = settings.customModelId,
                onValueChange = onCustomModelChange,
                label = { Text("Custom Model ID (optional override)") },
                placeholder = { Text("Active: ${settings.selectedModel}", color = palette.textMuted) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.primary,
                    unfocusedBorderColor = palette.glassBorder,
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary
                )
            )

            // Local API key risk disclosure
            Surface(
                color = Color(0x24FBBF24),
                border = BorderStroke(1.dp, palette.warning.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (encryptedStorageAvailable) {
                        "Security note: Your Gemini API key is stored only on this tablet using Android Keystore-backed EncryptedSharedPreferences and sent exclusively in the x-goog-api-key header. Even encrypted local storage carries risk on rooted/compromised devices — use a key with quota limits or revoke it anytime in Google AI Studio."
                    } else {
                        "Warning: EncryptedSharedPreferences is unavailable on this device. API key saving is disabled for your safety."
                    },
                    color = palette.warning,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}

@Composable
fun MascotAndAutomationSection(
    settings: GhostSettings,
    onSelectAccent: (MascotAccent) -> Unit,
    onSelectSize: (MascotSize) -> Unit,
    onRoamingChanged: (Boolean) -> Unit,
    onRoamingSpeedChanged: (Float) -> Unit,
    onAutoHideTypingChanged: (Boolean) -> Unit,
    onTtsChanged: (Boolean) -> Unit,
    onHapticChanged: (Boolean) -> Unit,
    onClickIndicatorChanged: (Boolean) -> Unit,
    onScreenshotPolicyChanged: (ScreenshotPolicy) -> Unit,
    onMaxStepsChanged: (Int) -> Unit,
    onRequireConfirmationChanged: (Boolean) -> Unit,
    onSaveHistoryChanged: (Boolean) -> Unit
) {
    val palette = LocalGhostPalette.current
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Mascot & Voice",
                color = palette.textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )

            Text("Glow Accent", color = palette.textMuted, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MascotAccent.entries.forEach { accent ->
                    val selected = settings.mascotAccent == accent
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(accent.primaryHex))
                            .clickable { onSelectAccent(accent) }
                            .padding(if (selected) 3.dp else 0.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                        }
                    }
                }
            }

            Text("Drone Size", color = palette.textMuted, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MascotSize.entries.forEach { size ->
                    val selected = settings.mascotSize == size
                    Surface(
                        color = if (selected) palette.primary.copy(alpha = 0.22f) else Color(0x281E293B),
                        border = BorderStroke(1.dp, if (selected) palette.primary else palette.glassBorder),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.clickable { onSelectSize(size) }
                    ) {
                        Text(
                            text = size.label,
                            color = if (selected) palette.primary else palette.textPrimary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            ToggleRow("Autonomous roaming", "Let GHOST glide slowly along tablet edges when idle.", settings.autoRoamingEnabled, onRoamingChanged)
            if (settings.autoRoamingEnabled) {
                Column {
                    Text(
                        "Roaming speed: ${String.format(Locale.US, "%.1fx", settings.roamingSpeedMultiplier)}",
                        color = palette.textMuted,
                        fontSize = 12.sp
                    )
                    Slider(
                        value = settings.roamingSpeedMultiplier,
                        onValueChange = onRoamingSpeedChanged,
                        valueRange = 0.4f..2.2f,
                        colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary)
                    )
                }
            }
            ToggleRow("Auto-dim while typing", "Shrink and fade slightly when the tablet keyboard opens.", settings.autoHideWhileTyping, onAutoHideTypingChanged)
            ToggleRow("Spoken TTS replies", "GHOST speaks short confirmations after completing a task.", settings.ttsEnabled, onTtsChanged)
            ToggleRow("Haptic tap feedback", "Subtle vibration when interacting with the drone.", settings.hapticFeedbackEnabled, onHapticChanged)
            ToggleRow("Click target ripple", "Show a brief glow ring where GHOST taps on screen.", settings.showClickIndicator, onClickIndicatorChanged)

            Spacer(Modifier.height(4.dp))
            Text(
                text = "Automation & Safety",
                color = palette.textPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )

            Text("Screenshot Vision Policy", color = palette.textMuted, fontSize = 12.sp)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ScreenshotPolicy.entries.forEach { policy ->
                    val selected = settings.screenshotPolicy == policy
                    Surface(
                        color = if (selected) palette.primary.copy(alpha = 0.16f) else Color(0x221E293B),
                        border = BorderStroke(1.dp, if (selected) palette.primary else palette.glassBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onScreenshotPolicyChanged(policy) }
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(policy.label, color = if (selected) palette.primary else palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(policy.description, color = palette.textMuted, fontSize = 11.sp)
                        }
                    }
                }
            }

            Column {
                Text(
                    "Max autonomous steps per task: ${settings.maxSteps}",
                    color = palette.textMuted,
                    fontSize = 12.sp
                )
                Slider(
                    value = settings.maxSteps.toFloat(),
                    onValueChange = { onMaxStepsChanged(it.toInt()) },
                    valueRange = 5f..35f,
                    steps = 5,
                    colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary)
                )
            }

            ToggleRow(
                "Confirm sensitive actions",
                "Always ask before sending messages, buying, deleting, or uninstalling.",
                settings.requireConfirmationForSensitive,
                onRequireConfirmationChanged
            )
            ToggleRow(
                "Save redacted task history",
                "Stores short summaries locally (never screenshots or passwords).",
                settings.saveTaskHistory,
                onSaveHistoryChanged
            )
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalGhostPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = palette.textMuted, fontSize = 11.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF04101A),
                checkedTrackColor = palette.primary
            )
        )
    }
}

@Composable
fun TaskHistoryAndPrivacySection(
    entries: List<TaskHistoryEntry>,
    onClearHistory: () -> Unit,
    onWipeAllData: () -> Unit
) {
    val palette = LocalGhostPalette.current
    val formatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Task History (${entries.size})",
                        color = palette.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (entries.isNotEmpty()) {
                        OutlinedButton(onClick = onClearHistory) {
                            Text("Clear", color = palette.textMuted, fontSize = 12.sp)
                        }
                    }
                }

                if (entries.isEmpty()) {
                    Text(
                        text = "No tasks run yet. Summon GHOST and tap the robot drone to issue your first command.",
                        color = palette.textMuted,
                        fontSize = 12.sp
                    )
                } else {
                    entries.take(15).forEach { entry ->
                        val color = when (entry.status) {
                            TaskStatus.COMPLETED -> palette.success
                            TaskStatus.FAILED -> palette.danger
                            TaskStatus.CANCELLED -> palette.warning
                        }
                        Surface(
                            color = Color(0x281E293B),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = entry.instruction,
                                        color = palette.textPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatusPill(label = entry.status.name.lowercase().replaceFirstChar { it.uppercase() }, color = color)
                                }
                                Text(entry.summary, color = palette.textMuted, fontSize = 11.sp)
                                Text(
                                    text = "${formatter.format(Date(entry.finishedAtMs))} · ${entry.stepCount} steps" +
                                        if (entry.appsVisited.isNotEmpty()) " · ${entry.appsVisited.joinToString(", ")}" else "",
                                    color = palette.textMuted.copy(alpha = 0.8f),
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = palette.primary)
                    Text(
                        text = "Privacy & Safety Controls",
                        color = palette.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "• No background screen recording — inspection runs only while an explicit user task is active.\n" +
                        "• Screenshots are never saved to disk or task history, and password fields automatically block screenshot capture.\n" +
                        "• GHOST never bypasses lock screens, biometrics, CAPTCHAs, or authentication prompts.\n" +
                        "• Cloud backups are disabled (allowBackup=false).",
                    color = palette.textMuted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = onWipeAllData,
                    border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.6f))
                ) {
                    Text("Wipe API Key, Settings & History", color = palette.danger, fontSize = 12.sp)
                }
            }
        }
    }
}
