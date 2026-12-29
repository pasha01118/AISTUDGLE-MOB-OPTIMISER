# Mobile Optimiser

An Android utility and diagnostics application built with Kotlin, Jetpack Compose (Material Design 3), WorkManager, Room, Firebase AI Logic, and optional on-device LiteRT-LM (`Qwen3-0.6B`) inference.

## Key Features

- **Battery Health Dashboard & Telemetry (`HardwareMonitorService`)**: Uses Android's `BatteryManager`, `ActivityManager`, and WorkManager periodic workers to track live battery capacity, charging state, voltage/current, estimated remaining time, RAM usage, and CPU telemetry.
- **Honest Diagnostics & Maintenance**: Measures real application cache size (`context.cacheDir`), inspects launcher-visible installed apps via `PackageManager`, and manages in-app Eco Power Profiles without fabricating unsupported OS/hardware actions.
- **AI Assistant with Human-in-the-Loop Confirmation**:
  - **Firebase AI Logic (Zero-Key Default)**: Connects to Gemini via Firebase AI Logic with Firebase App Check—no hardcoded API keys required.
  - **On-Device Offline AI (LiteRT-LM)**: Supports local `Qwen3-0.6B` execution and optional fallback when offline.
  - **Optional User-Supplied Endpoints (BYOK)**: Encrypts user-entered API credentials with Android Keystore AES-256-GCM, enforces HTTPS for remote endpoints, and excludes credentials from cloud backup/device transfer.
  - **Confirmation Gate (`AiActionGuard`)**: Model replies never auto-execute side effects; allowlisted actions require explicit user approval in the chat UI.
- **Home Screen Widgets**: Includes Battery Eco Profile and CPU Monitor widgets with per-install nonce verification for widget actions.

## Building & Running Locally

### Prerequisites
- [Android Studio](https://developer.android.com/studio) (Ladybug or newer)
- JDK 17
- Android SDK 36 (`compileSdk = 36`, `minSdk = 24`)

### Setup Steps
1. Clone the repository and open it in Android Studio.
2. **Debug Keystore**: The project's `debugConfig` signing block references `debug.keystore` at the repository root (required for consistent debug signing across environments). If you are building outside AI Studio and do not have a local `debug.keystore`, generate a local ephemeral one (never commit it):
   ```bash
   keytool -genkeypair -noprompt \
     -keystore debug.keystore \
     -storepass android \
     -alias androiddebugkey \
     -keypass android \
     -keyalg RSA -keysize 2048 -validity 365 \
     -dname "CN=Android Debug,O=Android,C=US"
   ```
3. **Environment Configuration**: Copy `.env.example` to `.env` if you need local build configuration variables. Do **not** embed production secrets in the APK; configure secrets in AI Studio's Secrets panel or let users supply their own keys in-app.
4. Build and run unit tests:
   ```bash
   ./gradlew :app:assembleDebug :app:testDebugUnitTest
   ```
   *(In AI Studio cloud containers without the Gradle wrapper, run `gradle :app:testDebugUnitTest`.)*

## Security & Privacy

See [SECURITY.md](SECURITY.md) for vulnerability reporting instructions and details on credential storage, backup exclusion rules, endpoint validation, and AI action confirmation safeguards.
