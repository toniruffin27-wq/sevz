# Sevz 0.1.29 (versionCode 43), 2026-12-12 (ET)
New: real offline speech (Vosk 0.3.75 / Kaldi, libvosk.so arm64-v8a + vosk-model-small-en-us-0.15 fetched by CI with a pinned zip SHA-256, per-file MANIFEST.sha256 re-checked on the tablet; model gitignored) driving live partial/final transcripts and spoken "yes, delete it" (exact phrase; it presses the same confirmed-delete button; tap still works). Google OAuth 2.0 Authorization Code + PKCE S256 for Drive (drive.file + drive.appdata) and Google Home SDM (sdm.service via Partner Connections), redirect com.sourceai.sevz:/oauth2redirect, state check, tokens sealed with an Android Keystore AES-256-GCM key, auto refresh, revoke; Kate pastes her own Client ID / SDM Project ID (nothing hardcoded; "Ready for OAuth Client ID" / "Not linked" until then); Drive v3 list + memory sync to appDataFolder; SDM device list + thermostat setpoint with readback (SDM covers Nest thermostats/cameras/doorbells/displays only). Signing-key mismatch: AuthBrokerService exported without the OS signature gate and verifies EVERY Binder call (UID -> package -> single current signer SHA-256 pin: com.sourceai.sevz/com.unfiltered.chat = 74e8ddb4...0683, com.sourcebots.app = f449f737...cc18). Universal cross-app memory (SQLite FTS5/FTS4 + hashed TF-IDF vectors, verified source app + timestamp) over the broker. One-time ADB wizard (green/amber pills, USB + Termux steps, per-line Copy + Copy all 8 commands for all three apps, Re-check with speech), every secure/global write gated by SecureSettingsGate.checkWriteSecureSettings, One UI locked-settings list. First-run hydration (broker, control plane, model extract + SHA-256 verify, spoken progress) and a SHA-256 + pinned-cert gated self-updater (Android still asks to confirm the install). Zero navy / zero blue across code and resources; 0.1.28 lock screen intact. Tests: tests/r029 (CI). UNTESTED on a device.

# Sevz 0.1.25 (versionCode 39), 2026-12-12 (ET)
New: Apple-style finish across the whole app. Typography: sans-serif / sans-serif-medium / sans-serif-light only (serif small-caps and script fonts removed), titles tracked -0.015. Roundness: 24dp buttons, 22dp pills, 20dp cards/bars/dialogs/bubbles, 18dp panels, 16dp inputs, glass sheen. Trim: anti-aliased multi-stop metallic gold (#FFF2B2 > #E6BE68 > #C89B3C > #8F6B24) at 1.25-1.5dp x DisplayMetrics.density with an inner highlight on buttons, cards, chat bubbles, header/input bars, fields, dialogs and the window frame (AppleTokens, AppleStyle.GoldTrim, SevzDialog theme). Kate: the thinking / step log box is removed from the main screen (steps still logged silently). Background (Kate: too gold): Day = pearl #FDFBFF > blush rose #F9D5E5 > orchid lavender #DFC5F5 > warm pearl #F7ECFA; Night = pure black #000000 / #050507 with twinkling stars (white + warm gold); zero blue; sacred-geometry shapes in metallic gold #FFD87A / #E6BE68 / #C89B3C and still rotating in both modes; gold otherwise only in the trim. Plasma star orb unchanged. Tests: tests/r025 (CI). UNTESTED on a device.

# Sevz 0.1.24 (versionCode 38), 2026-12-12 (ET)
New: internet pictures handled on the tablet (WebPics: DuckDuckGo i.js with kp=-1/p=-1, Bing adlt=off, Wikimedia Commons fallback; search_images + fetch_image, image_search alias), also when Sevz core in Termux is the brain; "can you get me a picture from the internet" answers yes and asks what; core JSON tool calls (search_images/image_search/fetch_image/search_web only) run on the tablet. Smooth voice: text cleanup, merged TTS queue, Soft Low 0.90/0.95, ElevenLabs voice_settings, Source Voice (Kokoro-82M in Termux, 127.0.0.1:8096, shared protocol) with gapless AudioTrack streaming and Android fallback. Background: blue removed (GSAI/SourceBots cream/peach day, charcoal night). GenPolicy: overbroad "photo of" token removed; named-person photos still refused. Tests: tests/r024 (CI). UNTESTED on a device. Also: provider picker for online pictures, photo edits and video (Cloudflare, Pollinations, Hugging Face, Local/OpenAI-compatible, custom providers with Vault-encrypted keys); NetPolicy allows only saved provider hosts; GenPolicy minor/real-person/deepfake refusals run before every provider; prompt lead-in keeps the subject.

# Sevz 0.1.12 (versionCode 26), 2026-12-05 (ET)
New: encrypted local memory (Memory page, Remember this, ~300-token keyword-ranked injection), job intake (SEND_TO_SEV; draft unless start=true + verified Great Source/SourceBots caller + Kate's one-time OK), optional adult pictures via Cloudflare Workers AI (OFF by default, the only online feature; refusals for minors/youthful terms and real/named people before sending). Unit tests: tests/r012 (run in CI). UNTESTED on a device.

# Source AI Sevz v0.1.0 (versionCode 1), status 2026-11-18 ~10:50 PM ET

The APK is SourceAISevz-v0.1.apk, also copied as SourceAI-Sevz-v0.1.apk. It is 102,860 bytes.
sha256 946a486f4c6807f6120b2f44b6b353fd9331a02438e1b1ebe740eb35b1bcd72e
Package: com.sourceai.sevz, minSdk 26, targetSdk 34. It is pure Java and contains no native libraries, so it runs on arm64 and every other ABI.
Signing cert SHA-256: 74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683. This is the same publisher as Great Source AI.
Drive (My Drive root): https://drive.google.com/file/d/13-WY6HGuG1h9zHBZnOTFk63cgWEweqJO/view?usp=drivesdk

Tests ran on emulator-5556 (AVD sevz30, API 30, x86_64, software rendering). They used the test build (-PtestHooks), which has mocked model tool calls and the Demo Shop sample. The release APK has the test hooks compiled out, and Demo Shop, Vault and HandsService are disabled in its manifest.

## Verified (proof in test-shots/)
- **Launch and HUD:** 01-launch-hud.png. The release build launches: 50-release-launch.png.
- **Sri Yundura orb:** IDLE, LISTENING, THINKING and RESPONDING screenshots in orb-*.png, plus orb-RESPONDING-frame1/2.png. Runs at about 7-11 fps on the software emulator. Real-phone fps is not measured.
- **Files:**
  - list/search by name, type and date; read text; PDF page count and text; image EXIF.
  - Create folder, plus move and rename with a confirmation dialog.
  - Delete moves the file to "Sevz Trash". The dialog blocks: the file was unchanged while it was open, Cancel left it alone, and confirming moved it to the trash.
  - Proof: t1-files-log.txt, 10-*, 11-*, 12-*.
- **Device tools:**
  - set_alarm and set_timer intents, and set_reminder via AlarmManager. The reminder notification fired.
  - device_info, search_contacts, read_clipboard, flashlight call.
  - create_calendar_event intent, call_number (confirmation, then dialer), draft_sms intent, open_url, web_search, open_app, read_notifications.
  - Proof: t2-device-log.txt, t2-run.txt, 20-call-confirm.png, 21-dialer-opened.png.
- **Voice switch by command:** "switch to the lady voice" and "switch to the gentleman voice" work. Proof: t3-voice-net-log.txt, 30-voice-switch-lady.png. The emulator has no TTS engine, so the actual Google voice wasn't heard.
- **Privacy allowlist:**
  - openrouter.ai connects.
  - example.com is blocked (not on the allowlist), and http:// is blocked (not https).
  - Private mode blocks openrouter.ai.
  - Proof: t3-voice-net-log.txt.
- **Tablet:** release build in landscape at 2560x1600, density 320: 51-release-tablet-2560x1600.png.

## Partially verified
- **Command Center:** About me, How to respond, Rules and voice presets are shown in the release. CC.block() is built into the system prompt of every request, and that code ran in every mocked run, but the recorded request bodies weren't grepped before the release replaced the test build. Jobs are hidden.

## Partially verified, so HIDDEN/OFF in the release
- **Sevz hands (accessibility):**
  - read_screen works, password fields show as hidden, and type_text by field works (t4 logs).
  - tap by text hit Sevz's own window, because the HUD came to the front. The gate caught it (41-hands-submit-gate.png).
  - Fix needed: refuse to act on Sevz's own window. The service is disabled in the release.

## Built but NOT verified, so HIDDEN/OFF in the release (v0.2)
- Login vault (Keystore AES-GCM, placeholders and scrub).
- Approval-code gate, Trusted actions, lockout.
- checkout_checkpoint / payments, spending cap.
- send_email / send_sms / send_message auto-send with the 5-second banner and the Sent-by-Sevz log.
- Jobs, ElevenLabs slots, 2FA from notifications.
- A real OpenRouter end-to-end tool call: 0 of the allowed 3 requests were used.

## 0.1.26 (vc40) - Dec 12, 2026
- ProcessSession: process-lifetime unlock (no re-lock on background/Home/screen-off/DeX); EcosystemAuthBroker with signature-level permission + caller cert check + scoped tokens (routine silent, destructive/external-send one confirm).
- CommandCenterClient (SourceBots 6-endpoint loopback, Great Source AI, worker bots), SmartHomeConnector (Google Home APIs path, schema validation, confirm gate, plain state reports, honest not-linked), VoiceTurnController (VAD 700ms pause / 1200ms commit, 200ms barge-in, live partials, offline ASR adapter, no Google speech).
- Logic modules + 81 unit tests (tests/r026). NOT yet wired into screens; Approvals code flow unchanged. UNTESTED on hardware.

## 0.1.27 (vc41) - Dec 12, 2026
- Part 9 luxury layer: LuxuryTokens/LuxuryUi. Day sky everywhere (Kit pages, Ui pages, live screens, lock) = pearl #FDFBFF > blush rose #F9D5E5 > GSAI soft light peach #FFE5D4 > #FFD8BE at GSAI lock-screen stop positions; zero blue. Night unchanged (pure black + stars); night lock screen ends in GSAI dusky peach. Gold-trimmed glass cards, gold ripple + haptic + eased press on every Ui/header/Luxury button, shared empty/loading/error states, 9 new VectorDrawables.
- 0110 process-lifetime lock screen (LockOverlay, GSAI style, vector emblem, round gold keypad) on cold start only; Lock button in header and Settings revokes every suite token (EcosystemAuthBroker.lockAndRevoke).
- Live screens: Command Center (BotsHubActivity: SourceBots 127.0.0.1:8097 real endpoints, idle/busy, ids hidden unless asked, transcripts, prompts, create, confirmed-only delete), Smart Home & Connectors (honest not-linked Google Home / Drive), Device control (WRITE_SECURE_SETTINGS check, ADB lines, live readback toggles), Live voice (AudioRecord 16 kHz + AEC, VAD 700/1200 ms, 200 ms barge-in, offline ASR hook).
- AuthBrokerService: bound Binder service behind com.sourceai.permission.ECOSYSTEM_AUTH, caller uid/package/cert checked every call.
- Tests: tests/r027 (CI). UNTESTED on a device.
