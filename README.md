# GHOST — Autonomous Android Tablet AI Assistant

GHOST is a native Kotlin + Jetpack Compose Android tablet AI companion featuring a floating customizable mascot overlay, a 7-item long-press contextual menu, dynamic state-adaptive UI, multi-provider AI switching, Android AccessibilityService automation, and voice interaction.

## Phase 1 & Phase 2 Features
- **Mascot Engine & Customization** (`RobotDroneView`, `MascotPhysics`, `MascotCustomizationManager`):
  - 3 switchable animated characters: **Chibi Drone**, **Spirit Orb**, and **Desk Buddy**.
  - Custom size, accent glow, opacity, animation speed, roaming toggle/speed, idle animation toggle, floating anchor (`Remember last`, edges, corners), and optional UI sound effects.
  - Remembers its last dragged screen position across restarts and automatically dims/avoids the soft keyboard.
- **Dual Mascot Interactions** (`FloatingOverlayManager`, `MascotMenuManager`):
  - **Single Tap** → opens the dynamic compact AI assistant popup (session conversation area, voice waveform, thinking pulse, progress + Pause/Stop, Success celebration, Error Retry & recovery, confirmation card).
  - **Long Press (480ms)** → opens the 7-item contextual menu placed dynamically beside the mascot: **AI Providers**, **Settings**, **Change Mascot**, **Appearance**, **Task History**, **Pause / Resume Agent**, and **Close Menu**.
- **Multi-Provider AI Architecture** (`ProviderManager` + vendor adapters):
  - **Google Gemini** (`GeminiProvider` — `x-goog-api-key`, structured JSON schema, dynamic model list, multimodal vision)
  - **OpenRouter** (`OpenRouterProvider` — `https://openrouter.ai/api/v1`)
  - **OpenAI** (`OpenAIProvider` — Chat Completions JSON + vision)
  - **Anthropic Claude** (`AnthropicProvider` — `/v1/messages` + `anthropic-version` + image blocks)
  - **Custom API** (`CustomProvider` — supports OpenAI-compatible, Anthropic Messages, or Gemini `generateContent` formats)
  - Live switching at any time with no restart, real **Test Connection** (classifying invalid keys, credits/402, 404 model/endpoint errors, rate limits/429, and network errors), **Fetch Models**, paste button, password-masked key input, and per-provider reset/delete.
- **Hybrid Screen Understanding & Autonomous Execution** (`GhostAccessibilityService`, `ScreenUnderstandingEngine`, `TaskPlanner`, `ActionExecutor`, `SafetyGuard`):
  - Pruned interactive UI node hierarchy + smart on-demand compressed screenshots (`takeScreenshot()` on Android 11+; automatically blocked on password fields).
  - 17 structured action types with loop/stagnation detection, click target ripple feedback, pause/resume gate, instant Stop control, and deterministic confirmation checks for sensitive actions.
- **Voice Interaction** (`VoiceController`): On-demand Android `SpeechRecognizer` with live animated waveform + optional `TextToSpeech` replies.
- **Security & Persistence** (`SecureCredentialManager`, `SecureSettingsRepository`, `TaskHistoryStore`):
  - All provider API keys encrypted on-device with Android Keystore-backed `EncryptedSharedPreferences` (`allowBackup="false"`).
  - Keys are never hardcoded, never logged, and never displayed in full after saving (only `••••••••xxxx`).

## Project Structure
```
app/src/main/java/com/ghost/assistant/
├── accessibility/   GhostAccessibilityService.kt
├── ai/              GeminiModels.kt, GeminiPrompts.kt, GeminiApiClient.kt
│   └── providers/   AiProvider.kt, ProviderConfig.kt, ProviderHttpSupport.kt,
│                    ProviderManager.kt, GeminiProvider.kt, OpenAiChatWireClient.kt,
│                    OpenAIProvider.kt, OpenRouterProvider.kt, AnthropicProvider.kt,
│                    CustomProvider.kt
├── apps/            AppRegistry.kt
├── executor/        SafetyGuard.kt, ActionExecutor.kt
├── mascot/          MascotState.kt, MascotPhysics.kt, MascotCustomizationManager.kt,
│                    RobotDroneView.kt, ClickIndicatorView.kt
├── memory/          TaskMemory.kt, TaskHistoryStore.kt
├── overlay/         OverlayLifecycleOwner.kt, MascotMenuManager.kt,
│                    FloatingOverlayManager.kt, GhostOverlayService.kt
├── planner/         TaskPlanner.kt
├── screen/          UiModels.kt, ScreenUnderstandingEngine.kt
├── settings/        GhostSettings.kt, SecureCredentialManager.kt,
│                    SecureSettingsRepository.kt, PermissionHelper.kt
├── ui/              MainActivity.kt, MainViewModel.kt, SettingsSections.kt
│   ├── overlay/     DynamicUIManager.kt, CompactAssistantPopup.kt,
│   │                MascotRadialMenu.kt, ProviderConfigDialog.kt, OverlaySubDialogs.kt
│   └── theme/       GhostTheme.kt, GlassComponents.kt
└── voice/           VoiceController.kt
```

## Security & Privacy Notes
- **Local Key Storage Risk**: Even Android Keystore-backed encrypted local storage carries risk on rooted or compromised devices. Always use restricted API keys with spending/quota limits and revoke them anytime in your provider console.
- **No Secret Recording**: Accessibility screen inspection runs only during user-initiated tasks; screenshots are never written to disk or task history, and password fields automatically disable screenshot capture.
- **Auth Boundaries**: GHOST never bypasses lock screens, biometrics, CAPTCHAs, or credential prompts.

## Building & Running

### Option A — GitHub Actions (No PC Needed)
1. Push this folder to a GitHub repository.
2. Open the **Actions** tab → **Build GHOST APK** (runs automatically on push to `main`/`master`, or trigger manually with **Run workflow**).
3. Download the **`GHOST-debug-apk`** artifact, unzip, and install `app-debug.apk` on your tablet.

### Option B — Android Studio (Local)
1. Open `/storage/emulated/0/Project Anti` in **Android Studio** (Ladybug or newer; AGP `8.7.3`, Gradle `8.9`, Kotlin `2.0.21`, JDK 17, Android SDK 35).
2. Let Gradle sync, then run unit tests (`./gradlew testDebugUnitTest`) and build (`./gradlew assembleDebug`).
3. Install on an Android 8.0+ tablet (Android 11+ / API 30+ recommended for `takeScreenshot()`).
4. Grant **Floating Overlay** permission, enable **GHOST Autonomous Assistant** in **Accessibility Settings** (allow restricted settings in App Info if sideloaded on Android 15), configure your preferred AI provider key, test connection, and tap **Summon GHOST**.
