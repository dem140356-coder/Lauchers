# Aura AI Launcher (`AuraLauncherAI`)

A futuristic, human-like Android **AI Assistant + Custom Home Screen Launcher** built with **Kotlin + Jetpack Compose**.

## Key Features
- **Custom Home Screen Launcher (`CATEGORY_HOME`)**: Opens when you unlock your phone or press Home, greeting you with your personalized name (default: `Boss`, editable in Settings), live HUD clock, battery telemetry, searchable App Drawer, and quick dock.
- **Human-like Hybrid AI Brain**:
  - Supports **Google Gemini**, **OpenAI**, and **Groq** APIs with multi-step autonomous tool calling & screen awareness.
  - Built-in **Offline Smart Hinglish/English Engine** (works even without an API key) + **Live Internet Search & Webpage Reader** (`WebResearchTool`).
- **3-Engine Device Control (Use 1, 2, or All 3 Together)**:
  1. **Standard Android Control**: Contacts fuzzy lookup (`"Bhai ko call karo"`), direct calling, Accessibility UI automation (tap by text, type text, scroll, back/home/screenshot, read screen), Notification reader, Torch, Volume, Alarms, WhatsApp, YouTube.
  2. **Shizuku / ADB Deep Control**: Elevated shell automation (`IShizukuService.aidl` + `ShizukuUserService`) for silent Wi-Fi/Bluetooth toggles, input injection, and shell commands without root.
  3. **Root (`su`) System Control**: Full superuser execution when rooted and enabled in Control Center.
- **Background Service & Voice**:
  - Persistent `AuraBackgroundService` (auto-starts on boot via `BootReceiver`) + Quick Settings Tile (`Ask Aura AI`).
  - Voice input (`SpeechRecognizer`, `en-IN`) + natural `TextToSpeech` voice replies.

## Building the APK
### Option 1: GitHub Actions (No PC / Android Studio needed)
1. Push this folder to a GitHub repository (`main` or `master` branch).
2. Open the **Actions** tab -> **Build Aura Launcher APK** (`.github/workflows/build-apk.yml`).
3. Download the generated `AuraLauncherAI-debug-apk` artifact (`app-debug.apk`) and install it on your phone.

### Option 2: Android Studio
1. Open the `AuraLauncherAI` folder in Android Studio (JDK 17, Android SDK 35).
2. Sync Gradle and run **Build -> Build Bundle(s) / APK(s) -> Build APK(s)**.

## First-Time Setup on Phone
1. Open **Control Center** (shield icon on top right of home screen):
   - Tap **Grant Call & Mic** for Contacts, Phone, Mic & Notification permissions.
   - Tap **Accessibility** and enable **Aura AI Device Control**.
   - Tap **Notifications** and enable **Aura Notification Reader**.
   - Tap **Set Home Launcher** and select **Aura AI Launcher**.
   - Optionally authorize **Shizuku** and/or **Root**!
2. Open **Settings** (gear icon) to set your name, assistant name, and AI API key (Gemini / OpenAI / Groq).

## What's new (AI brain + security upgrade)
- **Agent loop (8 steps):** plan -> act -> re-read screen -> continue, so multi-screen tasks finish by themselves.
- **Persistent memory:** `yaad rakh ...` facts and last chat turns survive restarts; clear chat keeps facts and routines.
- **Reminders / timers:** `30 minute baad dawai yaad dilana` (works offline too).
- **Routines:** ask Aura to save a routine (e.g. "good morning"), then just say its name.
- **Safety gate:** content from web pages / notifications can't trigger call, WhatsApp, typing or shell; destructive shell commands are refused.
- **Owner lock:** first phone to log in with the Admin PIN becomes Owner (Firebase `aura_owner`); admin login is hidden on other phones (long-press the lock icon on the gate to reveal it). Set `default_firebase_db_url` in `res/values/strings.xml`.
- **PIN security:** salted SHA-256 hash, min 6 chars, 5 wrong tries = 60s lockout, "Release Owner" button in Admin Panel.
- **Mic beep fix:** `BeepGuard` mutes the recognizer ding only around start/stop and always auto-restores.

## Voice assistant upgrade (works with the app closed)
- **Always listening, app closed too:** the background service handles wake word + command by itself and replies in Hinglish by voice. Grant in Control Center: *Unrestricted Battery* and *Display Over Other Apps* (needed to open apps from the background).
- **Voice authentication:** enroll the Owner voice in Settings. With a Gemini key + enrolled voice, Aura uses its own microphone loop (no beeps); only enrolled voices are transcribed, strangers are ignored and their audio never leaves the phone.
- **Many voices:** Owner can add Guest voices (Settings). Guests get limited permissions (no unlock, calls, WhatsApp, shell, memory edits).
- **"Mobile lock karo / unlock karo":** lock via Accessibility/Device Admin; unlock via Shizuku/Root, only for the verified Owner voice. Optional screen-lock PIN is stored encrypted in the Android Keystore.
- **Smarter AI:** always replies in Hinglish, asks one short question when a request is unclear, asks confirmation before risky actions, and opens apps directly ("claude open karo").
- API keys are entered in the app (Settings), never stored in the repo.
