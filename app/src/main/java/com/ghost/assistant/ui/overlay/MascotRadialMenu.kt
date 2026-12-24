package com.ghost.assistant.ui.overlay

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghost.assistant.overlay.MascotMenuAction
import com.ghost.assistant.settings.MascotAccent
import com.ghost.assistant.ui.theme.GhostTheme
import com.ghost.assistant.ui.theme.GlassCard
import com.ghost.assistant.ui.theme.LocalGhostPalette

/**
 * Animated contextual floating menu triggered by long-pressing the mascot.
 * Contains all 7 required actions in a compact tablet-friendly layout.
 */
@Composable
fun MascotRadialMenu(
    accent: MascotAccent,
    agentPaused: Boolean,
    activeProviderLabel: String,
    items: List<MascotMenuAction>,
    onSelectAction: (MascotMenuAction) -> Unit
) {
    GhostTheme(accent = accent) {
        val palette = LocalGhostPalette.current
        var visible by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { visible = true }

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + scaleIn(
                initialScale = 0.82f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
            )
        ) {
            GlassCard(
                modifier = Modifier
                    .width(236.dp)
                    .padding(4.dp),
                cornerRadius = 22.dp,
                borderColor = palette.primary.copy(alpha = 0.5f)
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "GHOST MENU · $activeProviderLabel",
                        color = palette.textMuted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )

                    items.forEach { action ->
                        val icon = when (action) {
                            MascotMenuAction.AI_PROVIDERS -> Icons.Rounded.AutoAwesome
                            MascotMenuAction.SETTINGS -> Icons.Rounded.Settings
                            MascotMenuAction.CHANGE_MASCOT -> Icons.Rounded.Face
                            MascotMenuAction.APPEARANCE -> Icons.Rounded.Palette
                            MascotMenuAction.TASK_HISTORY -> Icons.Rounded.History
                            MascotMenuAction.PAUSE_AGENT -> if (agentPaused) Icons.Rounded.PlayCircle else Icons.Rounded.PauseCircle
                            MascotMenuAction.CLOSE_MENU -> Icons.Rounded.Close
                        }
                        val tint = when (action) {
                            MascotMenuAction.AI_PROVIDERS -> palette.primary
                            MascotMenuAction.PAUSE_AGENT -> if (agentPaused) palette.success else palette.warning
                            MascotMenuAction.CLOSE_MENU -> palette.textMuted
                            else -> palette.textPrimary
                        }
                        val label = if (action == MascotMenuAction.PAUSE_AGENT && agentPaused) {
                            "Resume Agent"
                        } else {
                            action.label
                        }

                        Surface(
                            color = if (action == MascotMenuAction.AI_PROVIDERS) {
                                palette.primary.copy(alpha = 0.14f)
                            } else {
                                Color(0x281E293B)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (action == MascotMenuAction.AI_PROVIDERS) palette.primary.copy(alpha = 0.45f)
                                else palette.glassBorder.copy(alpha = 0.45f)
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectAction(action) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = tint,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = label,
                                    color = if (action == MascotMenuAction.CLOSE_MENU) palette.textMuted else palette.textPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
