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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ghost.assistant.ai.GeminiResult
import com.ghost.assistant.ai.providers.ConnectionState
import com.ghost.assistant.ai.providers.CustomApiFormat
import com.ghost.assistant.ai.providers.ProviderConfig
import com.ghost.assistant.ai.providers.ProviderManager
import com.ghost.assistant.ai.providers.ProviderType
import com.ghost.assistant.settings.MascotAccent
import com.ghost.assistant.ui.theme.GhostTheme
import com.ghost.assistant.ui.theme.GlassCard
import com.ghost.assistant.ui.theme.LocalGhostPalette
import com.ghost.assistant.ui.theme.StatusPill
import kotlinx.coroutines.launch

/**
 * Floating dark-glassmorphism multi-provider AI configuration dialog.
 * Supports Google Gemini, OpenRouter, OpenAI, Anthropic Claude, and Custom APIs
 * with real Keystore encryption, paste button, model fetching, and live testing.
 */
@Composable
fun ProviderConfigDialog(
    accent: MascotAccent,
    configs: List<ProviderConfig>,
    activeProviderId: String,
    configuredCredentialIds: Set<String>,
    providerManager: ProviderManager,
    showCloseControls: Boolean = true,
    onClose: () -> Unit = {},
    onActiveChanged: () -> Unit = {}
) {
    GhostTheme(accent = accent) {
        val palette = LocalGhostPalette.current
        val clipboard = LocalClipboardManager.current
        val scope = rememberCoroutineScope()

        var selectedId by remember { mutableStateOf(activeProviderId) }
        val currentConfig = configs.firstOrNull { it.providerId == selectedId } ?: configs.first()

        var displayNameInput by remember(selectedId) { mutableStateOf(currentConfig.displayName) }
        var baseUrlInput by remember(selectedId) { mutableStateOf(currentConfig.baseUrl) }
        var selectedModelInput by remember(selectedId) { mutableStateOf(currentConfig.selectedModel) }
        var customModelInput by remember(selectedId) { mutableStateOf(currentConfig.customModelId) }
        var apiFormatInput by remember(selectedId) { mutableStateOf(currentConfig.apiFormat) }
        var apiKeyInput by remember(selectedId) { mutableStateOf("") }
        var showApiKey by remember(selectedId) { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var feedback by remember(selectedId) { mutableStateOf<Pair<String, Boolean>?>(null) }

        val hasSavedKey = selectedId in configuredCredentialIds
        val maskedHint = remember(selectedId, configuredCredentialIds) {
            providerManager.getMaskedKeyHint(selectedId)
        }
        val isActive = selectedId == activeProviderId

        LaunchedEffect(currentConfig.cachedModels) {
            if (selectedModelInput.isBlank() && currentConfig.cachedModels.isNotEmpty()) {
                selectedModelInput = currentConfig.cachedModels.first()
            }
        }

        fun draftConfig(): ProviderConfig = currentConfig.copy(
            displayName = if (currentConfig.type == ProviderType.CUSTOM) {
                displayNameInput.trim().ifEmpty { "Custom API" }
            } else {
                currentConfig.type.displayName
            },
            baseUrl = baseUrlInput.trim(),
            selectedModel = selectedModelInput.trim(),
            customModelId = customModelInput.trim(),
            apiFormat = apiFormatInput
        )

        GlassCard(
            modifier = Modifier
                .width(372.dp)
                .heightIn(max = 560.dp)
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
                // Header
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Hub, contentDescription = null, tint = palette.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "AI Providers",
                        color = palette.textPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    if (showCloseControls) {
                        IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = palette.textMuted)
                        }
                    }
                }

                // Provider selector tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    configs.forEach { cfg ->
                        val tabSelected = cfg.providerId == selectedId
                        val tabActive = cfg.providerId == activeProviderId
                        val tabIcon = when (cfg.type) {
                            ProviderType.GEMINI -> Icons.Rounded.AutoAwesome
                            ProviderType.OPENROUTER -> Icons.Rounded.Hub
                            ProviderType.OPENAI -> Icons.Rounded.Psychology
                            ProviderType.ANTHROPIC -> Icons.Rounded.AutoAwesome
                            ProviderType.CUSTOM -> Icons.Rounded.Tune
                        }
                        Surface(
                            color = if (tabSelected) palette.primary.copy(alpha = 0.22f) else Color(0x281E293B),
                            border = BorderStroke(
                                1.dp,
                                when {
                                    tabSelected -> palette.primary
                                    tabActive -> palette.success.copy(alpha = 0.6f)
                                    else -> palette.glassBorder
                                }
                            ),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.clickable { selectedId = cfg.providerId }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(tabIcon, contentDescription = null, tint = if (tabSelected) palette.primary else palette.textMuted, modifier = Modifier.size(14.dp))
                                Text(
                                    text = when (cfg.type) {
                                        ProviderType.GEMINI -> "Gemini"
                                        ProviderType.OPENROUTER -> "OpenRouter"
                                        ProviderType.OPENAI -> "OpenAI"
                                        ProviderType.ANTHROPIC -> "Claude"
                                        ProviderType.CUSTOM -> "Custom"
                                    },
                                    color = if (tabSelected) palette.primary else palette.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                if (tabActive) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(palette.success)
                                    )
                                }
                            }
                        }
                    }
                }

                // Provider status header
                val connColor = when (currentConfig.connectionState) {
                    ConnectionState.CONNECTED -> palette.success
                    ConnectionState.ERROR -> palette.danger
                    ConnectionState.TESTING -> palette.warning
                    ConnectionState.UNKNOWN -> palette.textMuted
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = currentConfig.displayName,
                        color = palette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    if (isActive) {
                        StatusPill(label = "Active", color = palette.success)
                    }
                    StatusPill(
                        label = when (currentConfig.connectionState) {
                            ConnectionState.CONNECTED -> "Connected"
                            ConnectionState.ERROR -> "Error"
                            ConnectionState.TESTING -> "Testing"
                            ConnectionState.UNKNOWN -> if (hasSavedKey) "Key Saved" else "Unset"
                        },
                        color = if (currentConfig.connectionState == ConnectionState.UNKNOWN && hasSavedKey) {
                            palette.primary
                        } else connColor
                    )
                }

                // Custom provider name & format
                if (currentConfig.type == ProviderType.CUSTOM) {
                    OutlinedTextField(
                        value = displayNameInput,
                        onValueChange = { displayNameInput = it },
                        label = { Text("Provider Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = providerFieldColors(palette.primary, palette.glassBorder, palette.textPrimary)
                    )
                    Text("Request format", color = palette.textMuted, fontSize = 11.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        CustomApiFormat.entries.forEach { fmt ->
                            val selected = apiFormatInput == fmt
                            Surface(
                                color = if (selected) palette.primary.copy(alpha = 0.16f) else Color(0x221E293B),
                                border = BorderStroke(1.dp, if (selected) palette.primary else palette.glassBorder),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { apiFormatInput = fmt }
                            ) {
                                Text(
                                    text = fmt.label,
                                    color = if (selected) palette.primary else palette.textPrimary,
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                // Base URL (shown for OpenRouter, OpenAI, Anthropic, Custom)
                if (currentConfig.type != ProviderType.GEMINI) {
                    OutlinedTextField(
                        value = baseUrlInput,
                        onValueChange = { baseUrlInput = it },
                        label = { Text(if (currentConfig.type == ProviderType.CUSTOM) "API Endpoint / Base URL" else "Base URL") },
                        placeholder = { Text(currentConfig.type.defaultBaseUrl.ifBlank { "https://api.example.com/v1" }, color = palette.textMuted) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = providerFieldColors(palette.primary, palette.glassBorder, palette.textPrimary)
                    )
                }

                // API key field with paste + show/hide
                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = {
                        Text(
                            if (hasSavedKey) "Replace API Key ($maskedHint)"
                            else "Paste API Key"
                        )
                    },
                    placeholder = { Text("Encrypted with Android Keystore", color = palette.textMuted) },
                    singleLine = true,
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Row {
                            IconButton(
                                onClick = {
                                    clipboard.getText()?.text?.trim()?.let { pasted ->
                                        if (pasted.isNotEmpty()) {
                                            apiKeyInput = pasted
                                            feedback = "Pasted key from clipboard." to false
                                        }
                                    }
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste API key", tint = palette.primary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { showApiKey = !showApiKey },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Show/hide key",
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = providerFieldColors(palette.primary, palette.glassBorder, palette.textPrimary)
                )

                // Model presets + Fetch Models
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Model", color = palette.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text(
                        text = "Fetch Models",
                        color = palette.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable(enabled = !busy) {
                            scope.launch {
                                busy = true
                                feedback = "Fetching models..." to false
                                when (val res = providerManager.fetchModels(draftConfig(), apiKeyInput.ifBlank { null })) {
                                    is GeminiResult.Success -> {
                                        if (selectedModelInput !in res.data) selectedModelInput = res.data.first()
                                        feedback = "Loaded ${res.data.size} models." to false
                                    }
                                    is GeminiResult.Error -> feedback = res.message to true
                                }
                                busy = false
                            }
                        }
                    )
                }

                if (currentConfig.cachedModels.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        currentConfig.cachedModels.take(30).forEach { modelId ->
                            val selected = customModelInput.isBlank() && selectedModelInput == modelId
                            Surface(
                                color = if (selected) palette.primary.copy(alpha = 0.22f) else Color(0x281E293B),
                                border = BorderStroke(1.dp, if (selected) palette.primary else palette.glassBorder),
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.clickable {
                                    selectedModelInput = modelId
                                    customModelInput = ""
                                }
                            ) {
                                Text(
                                    text = modelId,
                                    color = if (selected) palette.primary else palette.textPrimary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = customModelInput,
                    onValueChange = { customModelInput = it },
                    label = { Text("Custom model ID (optional)") },
                    placeholder = { Text("Active: ${selectedModelInput.ifBlank { currentConfig.type.defaultModel }}", color = palette.textMuted) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = providerFieldColors(palette.primary, palette.glassBorder, palette.textPrimary)
                )

                // Connection status & feedback
                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.primary)
                        Text("Contacting ${currentConfig.displayName}...", color = palette.textMuted, fontSize = 12.sp)
                    }
                }
                feedback?.let { (msg, isErr) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (!isErr && msg.startsWith("Saved")) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = palette.success, modifier = Modifier.size(14.dp))
                        }
                        Text(msg, color = if (isErr) palette.danger else palette.success, fontSize = 11.sp)
                    }
                } ?: run {
                    if (currentConfig.lastStatusMessage.isNotBlank()) {
                        Text(currentConfig.lastStatusMessage, color = palette.textMuted, fontSize = 11.sp, maxLines = 2)
                    }
                }

                // Action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                busy = true
                                feedback = "Testing connection..." to false
                                when (val res = providerManager.testConnection(draftConfig(), apiKeyInput.ifBlank { null })) {
                                    is GeminiResult.Success -> feedback = "Connected! ${res.data.take(40)}" to false
                                    is GeminiResult.Error -> feedback = res.message to true
                                }
                                busy = false
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Test", color = palette.primary, fontSize = 12.sp)
                    }

                    Button(
                        onClick = {
                            val res = providerManager.saveProviderConfig(
                                config = draftConfig(),
                                newApiKey = apiKeyInput.ifBlank { null }
                            )
                            when (res) {
                                is GeminiResult.Success -> {
                                    apiKeyInput = ""
                                    feedback = "Saved securely in Keystore!" to false
                                }
                                is GeminiResult.Error -> {
                                    feedback = res.message to true
                                }
                            }
                        },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Save", color = Color(0xFF04101A), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            providerManager.setActiveProvider(selectedId)
                            onActiveChanged()
                            feedback = "${currentConfig.displayName} is now active!" to false
                        },
                        enabled = hasSavedKey && !isActive,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isActive) Color(0x3334D399) else palette.secondary
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = if (isActive) "Active Provider" else "Use This Provider",
                            color = if (isActive) palette.success else Color.White,
                            fontSize = 12.sp
                        )
                    }
                    if (hasSavedKey) {
                        IconButton(
                            onClick = {
                                providerManager.removeApiKey(selectedId)
                                apiKeyInput = ""
                                feedback = "API key removed." to false
                            }
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Remove API key", tint = palette.danger)
                        }
                    }
                    if (showCloseControls) {
                        OutlinedButton(onClick = onClose) {
                            Text("Cancel", color = palette.textMuted, fontSize = 12.sp)
                        }
                    }
                }

                // Reset / delete full provider configuration
                if (hasSavedKey || currentConfig.baseUrl != currentConfig.type.defaultBaseUrl ||
                    currentConfig.customModelId.isNotBlank()
                ) {
                    Text(
                        text = "Reset & delete this provider configuration",
                        color = palette.danger.copy(alpha = 0.85f),
                        fontSize = 11.sp,
                        modifier = Modifier
                            .align(Alignment.End)
                            .clickable {
                                providerManager.deleteProviderConfiguration(selectedId)
                                apiKeyInput = ""
                                displayNameInput = currentConfig.type.displayName
                                baseUrlInput = currentConfig.type.defaultBaseUrl
                                selectedModelInput = currentConfig.type.defaultModel
                                customModelInput = ""
                                apiFormatInput = CustomApiFormat.OPENAI_COMPATIBLE
                                feedback = "Provider configuration deleted." to false
                            }
                            .padding(vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun providerFieldColors(primary: Color, border: Color, text: Color) =
    OutlinedTextFieldDefaults.colors(
        focusedBorderColor = primary,
        unfocusedBorderColor = border,
        focusedTextColor = text,
        unfocusedTextColor = text,
        cursorColor = primary,
        focusedContainerColor = Color(0x5508101E),
        unfocusedContainerColor = Color(0x3808101E)
    )
