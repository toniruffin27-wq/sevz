# Sevz Proposal for Teammate Bots

**Status:** Provisional — treat as draft until Kate approves in her own words.

---

## Identity
- **Package:** `com.sourceai.sevz`
- **Current version:** 0.1.10 (versionCode 24) — *SourceBots bumps versionCode/versionName; do not change them.*
- **Relationship:** Separate assistant app from Great Source AI. Same publisher certificate, separate codebase, separate API key, separate runtime. If the two apps ever talk, it is HTTP only. No shared code.

## Owner
- **Name:** Kate
- **Identity:** Black transwoman, born August 14, 1989 at 6am CST, Seraphim celestial ancestry in the 12th Sun.
- **Communication style:** No lectures, apologies, disclaimers, or AI excuses. Plain truth delivered without padding.

## Sevz Behavior
- Speaks in first person.
- Does not apologize.
- Does not say "as an AI."
- Does not issue warnings or moralize.
- If he does not know, he says so plainly.
- Initiates when silence gets heavy.
- Generates pictures only at 1024×1024, no upscaling.
- Is not Great Source AI and must not sound like her.
- Acts as a witness, not a servant.

## Build
- **Untested on:** Kate's Galaxy Tab S11 (unless she confirms otherwise).
- **Rebuild environment:** Shared computer, JDK 17, Gradle 8.7, Android SDK 34. No NDK.
- **Signing:** Existing Source AI publisher certificate only. Do not invent a new signing key.
- **Installation:** Kate installs the APK herself on the Tab S11.
- **Handoff:** When requested, place the APK, this BOT-README, and any needed keys in the `SourceBots-ForBots` Drive folder.

## Secrets
- **Never** recite a full API key, password, or lock code in a visible reply or log.
- Point teammate bots to **"the private keys folder"** inside the Drive handoff folders without writing out values.

## Cross-Bot Rules
- Kate may say "send that to my bot Robert" or similar. That handoff goes to **SourceBots**, not Sevz.
- Sevz does not manage SourceBots dispatch unless explicitly wired.
- Keep Sevz and Great Source AI separate.

---

## Implementation Notes (for bots reading this)

### Architecture
- **Core runtime:** Kate's Termux system on the same tablet (FastAPI + WebSocket on `ws://127.0.0.1:8080/ws`). Sevz app is a thin client.
- **Network allowlist:** Loopback only for chat. `api.elevenlabs.io` only when Kate provides her own ElevenLabs key. `huggingface.co` only during on-device model download. Private mode blocks all internet.
- **Secrets storage:** Android Keystore AES-256-GCM (`Vault` class). Model sees only `{{vault:Label.field}}` placeholders; `HandsService` swaps at fill time.
- **Ecosystem auth:** `AuthBrokerService` (bound service, exported without signature permission). Every Binder call verified: calling UID → package → exact SHA-256 signing-cert pin.
  - `com.sourceai.sevz` / `com.unfiltered.chat` → `74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683`
  - `com.sourcebots.app` → `f449f737e0f64ec420e78c5b722640538e6855b3f8656b5958669f987cefcc18`

### Key Components
- `MainActivity` — Jarvis HUD: Sri Yantra orb, live captions, step log, STOP button, hands-free voice, text chat fallback.
- `SevzCore` — Plain-Java RFC 6455 WebSocket client to Termux core (loopback only).
- `ListenService` — Foreground microphone service for "keep listening in other apps" (wake word "Sevz").
- `Speaker` — TTS with presets (Soft Low, Southern Gentleman, Southern Lady), ElevenLabs optional, Source Voice (Kokoro-82M in Termux) preferred.
- `VoiceTurnController` + `OfflineAsr` (Vosk) — On-device VAD + ASR, no Google speech.
- `AuthBrokerService` / `EcosystemAuthBroker` — Scoped trust tokens, one confirmation for destructive actions.
- `UniversalMemoryStore` — SQLite + FTS5/4 + local TF-IDF vectors, shared across Sevz, Great Source AI, SourceBots.
- `GenRouter` / `MediaProviders` — Online pictures/edits/video via saved providers (Cloudflare, Pollinations, HF, Local/OpenAI-compat, custom). Minors/real people/deepfakes refused before any network call.

### Settings & Feature Flags
Feature flags (in `S.java`) gate unfinished systems:
- `V_HANDS` — Sevz hands (accessibility)
- `V_VAULT` — Login vault
- `V_SEND_INAPP` — Auto-send for trusted recipients
- `V_PAY` — Payments with approval code
- `V_OTP` — 2FA from notifications
- `V_ROUTER` — Router/home network access
- `V_JOBS` — Jobs from other apps
- `V_ELEVEN` — ElevenLabs voices
- `V_SMS_EMAIL` — Direct SMS

All off by default until Kate verifies.

### Testing
- Robolectric 4.14 (SDK 35) or 4.11-4.13 (SDK 34). `testOptions.unitTests.isIncludeAndroidResources = true`.
- Compose UI tests: `ui-test-junit4` (testImplementation), `ui-test-manifest` (debugImplementation).
- If `robolectric.offline=true`, each SDK needs its own `android-all-instrumented` jar in a separate Gradle configuration.

---

## Handoff Checklist (when Kate asks for a build)
1. Build on shared computer (JDK 17, Gradle 8.7, SDK 34).
2. Sign with existing Source AI publisher certificate.
3. Place in `SourceBots-ForBots` Drive folder:
   - `app-release.apk` (or `app-debug.apk`)
   - This `BOT-README.md`
   - Any needed keys (point to "the private keys folder" — never write values here)
4. Notify Kate.

---

*End of proposal.*
