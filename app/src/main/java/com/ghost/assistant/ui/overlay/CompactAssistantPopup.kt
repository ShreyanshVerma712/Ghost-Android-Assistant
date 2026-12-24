package com.ghost.assistant.ui.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghost.assistant.mascot.MascotState
import com.ghost.assistant.memory.StepOutcome
import com.ghost.assistant.planner.TaskUiState
import com.ghost.assistant.settings.MascotAccent
import com.ghost.assistant.ui.theme.GhostTheme
import com.ghost.assistant.ui.theme.GlassCard
import com.ghost.assistant.ui.theme.LocalGhostPalette
import com.ghost.assistant.ui.theme.StatusPill
import kotlin.math.sin

/**
 * Dynamic, context-adaptive compact floating assistant panel.
 * Automatically reshapes its visible controls for Idle, Listening (waveform),
 * Thinking (dot pulse), Working/Paused (progress + Pause/Stop), Success, Error
 * (Retry + provider shortcut), and Confirming states.
 */
@Composable
fun CompactAssistantPopup(
    uiState: TaskUiState,
    accent: MascotAccent,
    isListening: Boolean,
    partialTranscript: String,
    activeProviderName: String,
    activeModelId: String,
    hasApiKey: Boolean,
    accessibilityConnected: Boolean,
    onSubmitCommand: (String) -> Unit,
    onToggleMic: () -> Unit,
    onPauseResume: () -> Unit,
    onStopTask: () -> Unit,
    onRetryTask: () -> Unit,
    onConfirmAction: (Boolean) -> Unit,
    onOpenProviders: () -> Unit,
    onOpenSettings: () -> Unit,
    onCollapse: () -> Unit
) {
    GhostTheme(accent = accent) {
        val palette = LocalGhostPalette.current
        var commandText by remember { mutableStateOf("") }

        val effectiveState = if (isListening) MascotState.LISTENING else uiState.mascotState
        val stateLabelAndColor = when (effectiveState) {
            MascotState.IDLE -> "Idle" to palette.primary
            MascotState.LISTENING -> "Listening" to Color(0xFFA78BFA)
            MascotState.THINKING -> "Thinking" to palette.primary
            MascotState.WORKING -> "Working" to palette.secondary
            MascotState.PAUSED -> "Paused" to palette.warning
            MascotState.SUCCESS -> "Done" to palette.success
            MascotState.ERROR -> "Error" to palette.danger
            MascotState.CONFIRMING -> "Confirm" to palette.warning
        }

        GlassCard(
            modifier = Modifier
                .width(344.dp)
                .padding(4.dp),
            cornerRadius = 24.dp,
            borderColor = stateLabelAndColor.second.copy(alpha = 0.5f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(stateLabelAndColor.second)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "GHOST",
                        color = palette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    Spacer(Modifier.width(6.dp))
                    StatusPill(label = stateLabelAndColor.first, color = stateLabelAndColor.second)
                    Spacer(Modifier.weight(1f))
                    // Provider switch chip
                    Surface(
                        color = Color(0x281E293B),
                        border = BorderStroke(1.dp, palette.glassBorder),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.clickable { onOpenProviders() }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.Hub, contentDescription = null, tint = palette.primary, modifier = Modifier.size(12.dp))
                            Text(
                                text = activeProviderName.substringBefore(" "),
                                color = palette.textPrimary,
                                fontSize = 10.sp,
                                maxLines = 1
                            )
                        }
                    }
                    IconButton(onClick = onOpenSettings, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = palette.textMuted, modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = onCollapse, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Collapse", tint = palette.textMuted, modifier = Modifier.size(17.dp))
                    }
                }

                // Missing setup banner
                if (!hasApiKey || !accessibilityConnected) {
                    Surface(
                        color = palette.warning.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, palette.warning.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { if (!hasApiKey) onOpenProviders() else onOpenSettings() }
                    ) {
                        Text(
                            text = if (!hasApiKey) {
                                "Tap to add your $activeProviderName API key."
                            } else {
                                "Tap to enable Accessibility Service for tablet control."
                            },
                            color = palette.warning,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                // Dynamic state body
                when (effectiveState) {
                    MascotState.LISTENING -> {
                        Surface(
                            color = Color(0x24A78BFA),
                            border = BorderStroke(1.dp, Color(0x66A78BFA)),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                VoiceWaveformIndicator(color = Color(0xFFC4B5FD))
                                Text(
                                    text = if (partialTranscript.isNotBlank()) "\"$partialTranscript\"" else "Listening for your command...",
                                    color = palette.textPrimary,
                                    fontSize = 13.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    MascotState.THINKING -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ThinkingDotsIndicator(color = palette.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(uiState.statusMessage, color = palette.textPrimary, fontSize = 13.sp, maxLines = 2)
                                Text("Step ${uiState.stepNumber}/${uiState.maxSteps} · $activeModelId", color = palette.textMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    MascotState.WORKING, MascotState.PAUSED -> {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (uiState.currentInstruction.isNotBlank()) {
                                Text(
                                    text = uiState.currentInstruction,
                                    color = palette.textMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(uiState.statusMessage, color = palette.textPrimary, fontSize = 13.sp, maxLines = 2)
                            val progress = if (uiState.maxSteps > 0) {
                                (uiState.stepNumber.toFloat() / uiState.maxSteps.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = if (uiState.isPaused) palette.warning else palette.primary,
                                trackColor = Color(0x3394A3B8)
                            )
                            if (uiState.isRunning) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = onPauseResume,
                                        modifier = Modifier.weight(1f),
                                        border = BorderStroke(1.dp, palette.warning.copy(alpha = 0.65f))
                                    ) {
                                        Icon(
                                            imageVector = if (uiState.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                            contentDescription = null,
                                            tint = palette.warning,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(if (uiState.isPaused) "Resume" else "Pause", color = palette.warning, fontSize = 12.sp)
                                    }
                                    Button(
                                        onClick = onStopTask,
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.danger)
                                    ) {
                                        Icon(Icons.Rounded.Stop, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Stop", color = Color.White, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }

                    MascotState.SUCCESS -> {
                        Surface(
                            color = palette.success.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, palette.success.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = palette.success, modifier = Modifier.size(20.dp))
                                Text(uiState.statusMessage, color = palette.textPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            }
                        }
                    }

                    MascotState.ERROR -> {
                        Surface(
                            color = palette.danger.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = palette.danger, modifier = Modifier.size(18.dp))
                                    Text(uiState.statusMessage, color = palette.textPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (uiState.currentInstruction.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = onRetryTask,
                                            modifier = Modifier.weight(1f),
                                            border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.6f))
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = palette.primary, modifier = Modifier.size(15.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Retry", color = palette.primary, fontSize = 11.sp)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = onOpenProviders,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("AI Providers", color = palette.textPrimary, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                    MascotState.CONFIRMING -> {
                        // Rendered by confirmation card below
                    }

                    MascotState.IDLE -> {
                        Text(
                            text = uiState.statusMessage,
                            color = palette.textMuted,
                            fontSize = 12.sp,
                            maxLines = 2
                        )
                    }
                }

                // Confirmation card
                AnimatedVisibility(visible = uiState.pendingConfirmation != null) {
                    val confirm = uiState.pendingConfirmation
                    if (confirm != null) {
                        Surface(
                            color = palette.warning.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, palette.warning.copy(alpha = 0.65f)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Shield, contentDescription = null, tint = palette.warning, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(confirm.riskBadge, color = palette.warning, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                Text(confirm.actionDescription, color = palette.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(confirm.reason, color = palette.textMuted, fontSize = 11.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { onConfirmAction(false) },
                                        modifier = Modifier.weight(1f),
                                        border = BorderStroke(1.dp, palette.danger.copy(alpha = 0.6f))
                                    ) {
                                        Text("Cancel", color = palette.danger, fontSize = 12.sp)
                                    }
                                    Button(
                                        onClick = { onConfirmAction(true) },
                                        modifier = Modifier.weight(1f),
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.warning)
                                    ) {
                                        Text("Allow", color = Color(0xFF1A1200), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // Compact session conversation feed when idle/after tasks
                if (!uiState.isRunning && !isListening && uiState.conversationLog.isNotEmpty() && uiState.pendingConfirmation == null) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 108.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        items(uiState.conversationLog.takeLast(6), key = { it.id }) { msg ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                            ) {
                                Surface(
                                    color = when {
                                        msg.isUser -> palette.primary.copy(alpha = 0.22f)
                                        msg.isError -> palette.danger.copy(alpha = 0.16f)
                                        else -> Color(0x331E293B)
                                    },
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(
                                        text = msg.text,
                                        color = if (msg.isError) palette.danger else palette.textPrimary,
                                        fontSize = 11.sp,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Recent step log during/after tasks
                if (uiState.recentSteps.isNotEmpty() && !isListening) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 92.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        items(uiState.recentSteps.takeLast(4).reversed()) { step ->
                            val dotColor = when (step.outcome) {
                                StepOutcome.SUCCESS -> palette.success
                                StepOutcome.FAILED -> palette.danger
                                else -> palette.warning
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(dotColor))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${step.stepNumber}. ${step.description}",
                                    color = palette.textMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Contextual suggestion chips only when not actively executing
                if (!uiState.isRunning && !isListening && uiState.pendingConfirmation == null) {
                    val suggestions = listOf("Open YouTube", "Open Chrome", "Settings dark mode")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        suggestions.forEach { chip ->
                            Surface(
                                color = Color(0x2238E8FF),
                                border = BorderStroke(1.dp, palette.glassBorder),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.clickable {
                                    commandText = ""
                                    onSubmitCommand(chip)
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = palette.primary, modifier = Modifier.size(12.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(chip, color = palette.textPrimary, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                // Input row (hidden only while awaiting safety confirmation)
                if (uiState.pendingConfirmation == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = commandText,
                            onValueChange = { commandText = it },
                            placeholder = {
                                Text(
                                    if (uiState.mascotState == MascotState.SUCCESS) "Continue or ask next..."
                                    else "Ask GHOST anything...",
                                    fontSize = 12.sp,
                                    color = palette.textMuted
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = palette.primary,
                                unfocusedBorderColor = palette.glassBorder,
                                focusedTextColor = palette.textPrimary,
                                unfocusedTextColor = palette.textPrimary,
                                cursorColor = palette.primary,
                                focusedContainerColor = Color(0x6608101E),
                                unfocusedContainerColor = Color(0x4408101E)
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (commandText.isNotBlank()) {
                                        val cmd = commandText
                                        commandText = ""
                                        onSubmitCommand(cmd)
                                    }
                                }
                            )
                        )

                        Surface(
                            color = if (isListening) Color(0xFFA78BFA) else Color(0x28A78BFA),
                            shape = CircleShape,
                            modifier = Modifier
                                .size(40.dp)
                                .clickable { onToggleMic() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isListening) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                    contentDescription = "Voice command",
                                    tint = if (isListening) Color(0xFF0A0F1A) else Color(0xFFC4B5FD),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }

                        if (uiState.isRunning && effectiveState != MascotState.WORKING && effectiveState != MascotState.PAUSED) {
                            Surface(
                                color = palette.danger,
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clickable { onStopTask() }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.Stop, contentDescription = "Stop", tint = Color.White, modifier = Modifier.size(19.dp))
                                }
                            }
                        } else if (!uiState.isRunning) {
                            Surface(
                                color = if (commandText.isNotBlank()) palette.primary else Color(0x2838E8FF),
                                shape = CircleShape,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clickable {
                                        if (commandText.isNotBlank()) {
                                            val cmd = commandText
                                            commandText = ""
                                            onSubmitCommand(cmd)
                                        }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Send,
                                        contentDescription = "Send command",
                                        tint = if (commandText.isNotBlank()) Color(0xFF04101A) else palette.primary,
                                        modifier = Modifier.size(17.dp)
                                    )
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
private fun VoiceWaveformIndicator(color: Color) {
    val transition = rememberInfiniteTransition(label = "voice_wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "wave_phase"
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(26.dp)
    ) {
        for (i in 0..6) {
            val h = 8f + 16f * ((sin(phase + i * 0.75f) + 1f) * 0.5f)
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(h.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(color)
            )
        }
    }
}

@Composable
private fun ThinkingDotsIndicator(color: Color) {
    val transition = rememberInfiniteTransition(label = "thinking_dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "dot_phase"
    )
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 0..2) {
            val alpha = 0.35f + 0.65f * ((sin(phase + i * 1.4f) + 1f) * 0.5f)
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = alpha))
            )
        }
    }
}
