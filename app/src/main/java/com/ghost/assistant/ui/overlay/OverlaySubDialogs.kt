package com.ghost.assistant.ui.overlay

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.ghost.assistant.mascot.FloatingAnchor
import com.ghost.assistant.mascot.MascotAppearance
import com.ghost.assistant.mascot.MascotCharacter
import com.ghost.assistant.mascot.MascotState
import com.ghost.assistant.mascot.RobotDroneView
import com.ghost.assistant.memory.TaskHistoryEntry
import com.ghost.assistant.memory.TaskStatus
import com.ghost.assistant.settings.GhostSettings
import com.ghost.assistant.settings.MascotAccent
import com.ghost.assistant.settings.MascotSize
import com.ghost.assistant.settings.ScreenshotPolicy
import com.ghost.assistant.ui.theme.GhostTheme
import com.ghost.assistant.ui.theme.GlassCard
import com.ghost.assistant.ui.theme.LocalGhostPalette
import com.ghost.assistant.ui.theme.StatusPill
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChangeMascotDialog(
    appearance: MascotAppearance,
    onSelectCharacter: (MascotCharacter) -> Unit,
    onClose: () -> Unit
) {
    GhostTheme(accent = appearance.accent) {
        val palette = LocalGhostPalette.current
        GlassCard(
            modifier = Modifier
                .width(340.dp)
                .padding(4.dp),
            cornerRadius = 24.dp,
            borderColor = palette.primary.copy(alpha = 0.5f)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Face, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Change Mascot", color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = palette.textMuted)
                    }
                }
                MascotCharacter.entries.forEach { character ->
                    val selected = appearance.character == character
                    Surface(
                        color = if (selected) palette.primary.copy(alpha = 0.16f) else Color(0x281E293B),
                        border = BorderStroke(1.dp, if (selected) palette.primary else palette.glassBorder),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectCharacter(character) }
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AndroidView(
                                factory = { ctx -> RobotDroneView(ctx) },
                                update = { view ->
                                    view.character = character
                                    view.mascotState = if (selected) MascotState.SUCCESS else MascotState.IDLE
                                    view.primaryAccentColor = appearance.accent.primaryHex.toInt()
                                    view.secondaryAccentColor = appearance.accent.secondaryHex.toInt()
                                },
                                modifier = Modifier.size(58.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(character.label, color = if (selected) palette.primary else palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(character.subtitle, color = palette.textMuted, fontSize = 11.sp)
                            }
                            if (selected) {
                                StatusPill(label = "Active", color = palette.success)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AppearanceDialog(
    appearance: MascotAppearance,
    onUpdate: ((MascotAppearance) -> MascotAppearance) -> Unit,
    onSnapToAnchor: () -> Unit,
    onClose: () -> Unit
) {
    GhostTheme(accent = appearance.accent) {
        val palette = LocalGhostPalette.current
        GlassCard(
            modifier = Modifier
                .width(352.dp)
                .heightIn(max = 520.dp)
                .padding(4.dp),
            cornerRadius = 24.dp,
            borderColor = palette.primary.copy(alpha = 0.5f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Palette, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Appearance", color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = palette.textMuted)
                    }
                }

                Text("Accent glow", color = palette.textMuted, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MascotAccent.entries.forEach { acc ->
                        val selected = appearance.accent == acc
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(acc.primaryHex))
                                .clickable { onUpdate { it.copy(accent = acc) } },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(Color.White))
                            }
                        }
                    }
                }

                Text("Mascot size", color = palette.textMuted, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MascotSize.entries.forEach { size ->
                        val selected = appearance.size == size
                        Surface(
                            color = if (selected) palette.primary.copy(alpha = 0.22f) else Color(0x281E293B),
                            border = BorderStroke(1.dp, if (selected) palette.primary else palette.glassBorder),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.clickable { onUpdate { it.copy(size = size) } }
                        ) {
                            Text(size.label, color = if (selected) palette.primary else palette.textPrimary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                }

                SliderRow(
                    label = "Opacity: ${(appearance.opacity * 100).toInt()}%",
                    value = appearance.opacity,
                    range = 0.35f..1.0f,
                    onChange = { v -> onUpdate { it.copy(opacity = v) } }
                )

                SliderRow(
                    label = "Animation speed: ${String.format(Locale.US, "%.1fx", appearance.animationSpeed)}",
                    value = appearance.animationSpeed,
                    range = 0.4f..2.2f,
                    onChange = { v -> onUpdate { it.copy(animationSpeed = v) } }
                )

                Text("Floating position", color = palette.textMuted, fontSize = 11.sp)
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
                            modifier = Modifier.clickable {
                                onUpdate { it.copy(floatingAnchor = anchor) }
                                onSnapToAnchor()
                            }
                        ) {
                            Text(anchor.label, color = if (selected) palette.primary else palette.textPrimary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                }

                OverlayToggleRow("Autonomous roaming", appearance.roamingEnabled) { v -> onUpdate { it.copy(roamingEnabled = v) } }
                OverlayToggleRow("Idle animations", appearance.idleAnimationsEnabled) { v -> onUpdate { it.copy(idleAnimationsEnabled = v) } }
                OverlayToggleRow("Sound effects", appearance.soundEffectsEnabled) { v -> onUpdate { it.copy(soundEffectsEnabled = v) } }
            }
        }
    }
}

@Composable
fun OverlayTaskHistoryDialog(
    accent: MascotAccent,
    entries: List<TaskHistoryEntry>,
    onClear: () -> Unit,
    onClose: () -> Unit
) {
    GhostTheme(accent = accent) {
        val palette = LocalGhostPalette.current
        val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
        GlassCard(
            modifier = Modifier
                .width(348.dp)
                .heightIn(max = 460.dp)
                .padding(4.dp),
            cornerRadius = 24.dp,
            borderColor = palette.primary.copy(alpha = 0.5f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Task History", color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (entries.isNotEmpty()) {
                        Text(
                            "Clear",
                            color = palette.danger,
                            fontSize = 12.sp,
                            modifier = Modifier.clickable { onClear() }.padding(horizontal = 6.dp)
                        )
                    }
                    IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = palette.textMuted)
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (entries.isEmpty()) {
                        Text("No completed tasks yet.", color = palette.textMuted, fontSize = 12.sp)
                    } else {
                        entries.take(20).forEach { entry ->
                            val c = when (entry.status) {
                                TaskStatus.COMPLETED -> palette.success
                                TaskStatus.FAILED -> palette.danger
                                TaskStatus.CANCELLED -> palette.warning
                            }
                            Surface(
                                color = Color(0x281E293B),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(entry.instruction, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                        StatusPill(label = entry.status.name.lowercase().replaceFirstChar { it.uppercase() }, color = c)
                                    }
                                    Text(entry.summary, color = palette.textMuted, fontSize = 11.sp)
                                    Text("${fmt.format(Date(entry.finishedAtMs))} · ${entry.stepCount} steps", color = palette.textMuted.copy(alpha = 0.75f), fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QuickSettingsDialog(
    settings: GhostSettings,
    accent: MascotAccent,
    onUpdateSettings: ((GhostSettings) -> GhostSettings) -> Unit,
    onOpenFullControlCenter: () -> Unit,
    onClose: () -> Unit
) {
    GhostTheme(accent = accent) {
        val palette = LocalGhostPalette.current
        GlassCard(
            modifier = Modifier
                .width(344.dp)
                .heightIn(max = 500.dp)
                .padding(4.dp),
            cornerRadius = 24.dp,
            borderColor = palette.primary.copy(alpha = 0.5f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Quick Settings", color = palette.textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = palette.textMuted)
                    }
                }

                Text("Screenshot Vision Policy", color = palette.textMuted, fontSize = 11.sp)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ScreenshotPolicy.entries.forEach { policy ->
                        val selected = settings.screenshotPolicy == policy
                        Surface(
                            color = if (selected) palette.primary.copy(alpha = 0.22f) else Color(0x281E293B),
                            border = BorderStroke(1.dp, if (selected) palette.primary else palette.glassBorder),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.clickable { onUpdateSettings { it.copy(screenshotPolicy = policy) } }
                        ) {
                            Text(
                                text = when (policy) {
                                    ScreenshotPolicy.SMART -> "Smart"
                                    ScreenshotPolicy.ALWAYS -> "Always"
                                    ScreenshotPolicy.ACCESSIBILITY_ONLY -> "Tree Only"
                                },
                                color = if (selected) palette.primary else palette.textPrimary,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                SliderRow(
                    label = "Max steps per task: ${settings.maxSteps}",
                    value = settings.maxSteps.toFloat(),
                    range = 5f..35f,
                    onChange = { v -> onUpdateSettings { it.copy(maxSteps = v.toInt()) } }
                )

                OverlayToggleRow("Confirm sensitive actions", settings.requireConfirmationForSensitive) { v -> onUpdateSettings { it.copy(requireConfirmationForSensitive = v) } }
                OverlayToggleRow("Spoken TTS replies", settings.ttsEnabled) { v -> onUpdateSettings { it.copy(ttsEnabled = v) } }
                OverlayToggleRow("Click target ripple", settings.showClickIndicator) { v -> onUpdateSettings { it.copy(showClickIndicator = v) } }
                OverlayToggleRow("Haptic tap feedback", settings.hapticFeedbackEnabled) { v -> onUpdateSettings { it.copy(hapticFeedbackEnabled = v) } }
                OverlayToggleRow("Save task history", settings.saveTaskHistory) { v -> onUpdateSettings { it.copy(saveTaskHistory = v) } }

                Button(
                    onClick = onOpenFullControlCenter,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, tint = Color(0xFF04101A), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Permissions & Full Settings", color = Color(0xFF04101A), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                    Text("Close", color = palette.textMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    val palette = LocalGhostPalette.current
    Column {
        Text(label, color = palette.textMuted, fontSize = 11.sp)
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary)
        )
    }
}

@Composable
private fun OverlayToggleRow(
    label: String,
    checked: Boolean,
    onChecked: (Boolean) -> Unit
) {
    val palette = LocalGhostPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = palette.textPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChecked,
            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF04101A), checkedTrackColor = palette.primary)
        )
    }
}
