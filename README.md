# InterviewCopilot Pro

Flagship native Android application (**Kotlin + Jetpack Compose Material 3 + Hilt + Room + CameraX**) built for ultra-low-latency live interview transcription, multimodal screen/whiteboard analysis, and glanceable OLED teleprompter responses powered by **Gemini 2.5 Flash** and **Deepgram Nova-3**.

## Screenshots (UI Previews)

> *High-fidelity UI previews matching the implemented Jetpack Compose Material 3 OLED screens.*

| Eye-Contact Teleprompter | Stealth Floating Overlay | Persona & Top-15 Vault | Coach Scorecard & BYOK |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/teleprompter.png" width="210" alt="Eye-Contact Teleprompter" /> | <img src="docs/screenshots/overlay.png" width="210" alt="Stealth Floating Overlay" /> | <img src="docs/screenshots/vault.png" width="210" alt="Persona & Top-15 Vault" /> | <img src="docs/screenshots/coach_byok.png" width="210" alt="Coach Scorecard & BYOK" /> |

## Key Capabilities
- **Dual-Mode Low-Latency Audio Pipeline (Foreground Service):**
  - **Engine A (Zero-Cost On-Device):** Android `SpeechRecognizer` with `EXTRA_PARTIAL_RESULTS` and an anti-5s-timeout auto-restart state machine.
  - **Engine B (Pro WebSocket Streaming):** OkHttp WebSocket client for **Deepgram Nova-3** (`diarize=true`, `utterance_end_ms=1200`) with optional `AudioPlaybackCapture` (`MediaProjection`) on Android 10+.
- **Gemini 2.5 Flash Adaptive Reasoning & Context Caching:**
  - Streams structured responses with 3-bullet **Anchor Summary** (`<=5` words each) pinned above an auto-scrolling script.
  - Real-time adaptive formatting for **Behavioral (STAR)**, **Technical (TL;DR -> 3 Mechanisms -> Trade-offs)**, **Coding (Clarifying Questions -> Big-O -> Clean Code)**, and automatic **Small-Talk Suppression**.
- **Multimodal "Snap & Solve":** 1-tap CameraX or screen snapshot compressed and streamed to Gemini 2.5 Flash Vision alongside live transcript context.
- **Pure OLED Black Eye-Contact Teleprompter & Stealth Overlay:**
  - 20/80 split main UI with font size & scroll speed sliders.
  - Translucent, draggable, resizable `SYSTEM_ALERT_WINDOW` floating bubble over Zoom/Meet/Teams with opacity slider and 1-tap **Panic Hide**.
- **Persona & Knowledge Vault + Coach Scorecard:**
  - Room DB profiles (Resume, JD, Company Notes, STAR Story Bank) + Top-15 Auto-Question Predictor + Post-Interview Scorecard with filler-word alerts.
- **BYOK Encrypted Key Vault:** AES-256-GCM `EncryptedSharedPreferences` for Gemini & Deepgram API keys with live latency diagnostics.

## Architecture (13 Gradle Modules)
- `:app` — Navigation, OLED theme, permission onboarding (`RECORD_AUDIO`, `CAMERA`, `POST_NOTIFICATIONS`, `SYSTEM_ALERT_WINDOW`, `MediaProjection`).
- `:core:model`, `:core:common`, `:core:security`, `:core:database`, `:core:network`, `:core:audio`, `:core:ai`
- `:feature:teleprompter`, `:feature:overlay`, `:feature:vault`, `:feature:history`, `:feature:settings`

## Build Debug APK
```bash
./gradlew assembleDebug
```
Output: `app/build/outputs/apk/debug/app-debug.apk`
