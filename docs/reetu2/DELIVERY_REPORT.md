# Reetu2.0 — Delivery Report (2026-12-25)

## Release (latest)
- Package: `com.reet.reetu2` · App label: `Reetu2.0`
- Version: `2.0.26` (`versionCode 226`)
- Branch: `reetu2-build` · code commit `6b367dc` (docs commit follows)
- CI run: [51781045598 — Build Reetu2.0 APK](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51781045598) — **success** (run #26)
- Artifact: `Reetu2-APK` (private workflow artifact; release publish is skipped automatically because preset API keys are baked in)
- Delivered APK on phone Downloads:
  - `Reetu2.0-2.0.26.apk`
  - `Reetu2.0-debug.apk` (same bytes)
  - Size: 84,966,496 bytes (~81 MiB)
  - SHA-256: `63f77eee0b7cfb9de5de2053093fa87754d3502d12059bfe15498c098da07675`
  - Signature: `apksigner verify` passed
    - Signer DN: `CN=Reet AI, OU=Mobile, O=Reet AI, L=Vadodara, ST=Gujarat, C=IN`
    - Certificate SHA-256: `7ec24b0f9c3979930cc17bbed35be9b58a2e41aa74506fa0b75dd4e8087a95e4`
- APK dex spot-check confirmed the new `Free Girl Voice` copy/errors and absence of the old Device Android TTS copy.

### What changed in 2.0.26
- **Android default TTS removed completely:** `TtsProviderType.DEVICE` removed from the enum; legacy stored `"DEVICE"` preference migrates automatically to `EDGE_FREE` (`TtsProviderType.fromStored`); `TextToSpeech` engine/imports/fallback removed from `TtsPlayer`; no `TTS_SERVICE` `<queries>` entry in manifest; synthesis failure now surfaces an honest error banner instead of silently falling back to device speech.
- **Free cute female Hindi + English voice default:** `Free Girl Voice` offers three real online female voices — `hi-IN-SwaraNeural` (Hindi/Hinglish girl), `en-IN-NeerjaExpressiveNeural` (expressive Indian English girl), and `en-IN-NeerjaNeural` (soft Indian English girl). All three were live-verified against the Edge-TTS Gradio endpoint in this session and returned valid MP3 audio (41,040 / 34,848 / 30,240 bytes). ElevenLabs female presets (`Nehal`, `Janvi`, `Jessica`, `Sarah`) remain optional; if Free Girl Voice fails and an ElevenLabs key exists, Reetu retries once with ElevenLabs.
- **Voice settings honesty:** Voice page, Settings privacy row, About privacy policy, Help/FAQ, and README now state online-only behavior and remove offline Device TTS advice. `Speak voice replies` toggle is now honored in inline voice mode (`AgentLoopRunner`/`ChatViewModel`).
- **Minimal Home HUD:** removed quick-command chips (`Battery status`, `Open WhatsApp`, `Brightness 40%`, `Read screen`), removed the bottom permission health pill, and reduced the top bar to a single **Settings** icon. Essential mic/permission blocker banners, the contextual **Open chat** button after replies, voice orb/transcript, and the mic button remain; all settings/permissions/voice/data controls live under Settings.
- **Tests/docs:** added JVM coverage for TTS provider migration/no-DEVICE/presets and inline-voice mute/toggle behavior; updated README, PRODUCT_SPEC, UI_DESIGN, historical review notes, and Obsidian Gold notes.

## Verification Completed (2.0.26)
- GitHub Actions (JDK 17, Android SDK 36, Gradle 8.14.3):
  - Backend proxy tests: `Ran 20 tests` → `OK`
  - JVM unit tests: 37 `@Test` methods across 5 suites (`AgentLoopAndDeviceTests`, `PhoneActionProtocolTests`, `ProviderChainAndMemoryTests`, `ReetUnitTests`, `ToolCatalogAndActionGateTests`) → passed via `:app:testDebugUnitTest`
  - `:app:assembleDebug` → `BUILD SUCCESSFUL` in 2m 31s
  - `apksigner verify --print-certs` passed
  - Verified build env: `REET_VERSION_CODE=226`, `REET_VERSION_NAME=2.0.26`
- Live free female voice check (Edge-TTS Gradio): `hi-IN-SwaraNeural` (Swara), `en-IN-NeerjaExpressiveNeural`, `en-IN-NeerjaNeural` all synthesized valid MP3 audio.

## Previous Build (2.0.25)
- Version `2.0.25` (`versionCode 225`), CI run [51778554940](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51778554940) — success.
- Delivered as `Reetu2.0-2.0.25.apk`; size 84,999,292 bytes; SHA-256 `410870a6f610055abae67d1d0e5b5d2d90e9d34b16e6da451fe72f1086f1c183`.
- Independent review docs merged (`UI_REVIEW.md`, `BRAIN_REVIEW.md`); Obsidian Gold UI revamp committed in `3277f72` / `62392b0`.

## What Is Implemented
- **Voice-first UI (Obsidian Gold revamp + minimal HUD):** pure AMOLED `#000000` black + monochrome white/grey chrome with a procedural golden-orange radio-frequency galaxy core (asymmetric spiral particles, nebula arcs, RF carrier waveform rings, rotating HUD rings/ticks/sweep, circuit traces, floating fragments, scanned holographic sweep, lens flare + white-hot nucleus) in `GalaxyCoreRenderer` / `ReetuOrb` and matching native `ReetuOrbOverlayView`; active HUD state label in energy gold; monochrome adaptive launcher and status icons; floating menu near-black with gold Talk row. Home HUD is orb + state/transcript + mic + one top Settings icon (no quick chips/health pill); contextual Open chat and permission banners remain. Includes tap-to-talk floating orb, optional wake word (default OFF), quick-settings tile, chat with structured ActionStep cards/timeline, ConfirmSheet for T2 actions, Chat history, Permissions Center, Settings, Memory, Providers, About. See `docs/reetu2/OBSIDIAN_GOLD_THEME.md`.
- **Voice:** Free Girl Voice (online female Hindi+English via Edge neural voices; default) + optional ElevenLabs female voices; Android Device TTS fully removed with honest synthesis-error reporting. Audio attachments support Whisper transcription (separate from TTS).
- **Brain:** deterministic Hinglish/Devanagari/English fast-path (`PhoneActionProtocol`), tool-call `AgentLoopRunner`, `ActionGate` policies (T0/T1 auto, T2 confirm, T3 refuse), confirm/reject parsing, request-session guard against double-send, cancellable requests/drafts preservation on voice turns.
- **Providers:** Free AI → preset Groq → user providers → proxy chain with failover, preset-secret protection, active-model/provider prioritization, Gemini key moved to header, Anthropic turn normalization, streaming cancellation cleanup, key masking/clearing via Android Keystore.
- **Memory/Persona:** Warm Reetu default (`ReetuStyle.WARM`) + optional Crisp Jarvis; local memory only; legacy romantic/default facts purged and never re-seeded; secrets blocked from memory/notes.
- **Phone & settings control:** brightness with real resource range and read-back, volume/ringer/DND, rotation, screen timeout, flashlight, guided Wi-Fi/Bluetooth/data/airplane/hotspot/location quick toggles via Accessibility/Quick Settings + Settings panels, battery/usage settings, notes, reminders (exact/inexact fallback, boot/time-change reschedule, missed-notification honesty), contacts, calls, SMS/WhatsApp compose-only (never silent send), calendar, camera/photo, YouTube/Spotify/app launch, clipboard safe summary, Device Admin lock, torch, etc.
- **Privacy/security:** no root/ADB/Shizuku/privileged bypass, no silent SMS/WhatsApp send, truthful permission/privacy copy, narrow localhost-only cleartext network config, launcher monochrome icon, accessibility config trimmed, unused permissions removed (location/all-files retained because Permissions Center surfaces them).

## Installation Status (Honest)
- The phone currently still has an **older installed build** (`versionCode 210`, installed APK SHA-256 `466c30b53ab207cd9d243b28a94f217a024cc0322a3a6bc4a2ff6b2ecac02fe1`).
- Latest `2.0.26` APK is delivered to phone Downloads, but unattended install from Termux is blocked on this Realme RMX5120 (Android 17, Device Owner `zz.zzz.zzzz`):
  - `pm install -r <path>` → system cannot read FUSE `/storage/...`
  - `pm install -r -S <size>` → `SecurityException: Permission Denial: doCreateSession ... INTERACT_ACROSS_USERS_FULL`
  - `pm install --user 0 -r -S <size>` → `NullPointerException` in `AppOpsService.checkPackage`
  - `/system/bin/am start` → `SecurityException: package=com.android.shell does not belong to uid=10624`
  - Termux `am broadcast` to `ai.antigem/ai.antigem.app.TermuxOpenReceiver` was previously fired with `file:///storage/emulated/0/Download/Reetu2.0-2.0.23.apk` (`application/vnd.android.package-archive`) to open the system package installer UI; that install was never confirmed. The `2.0.26` APK is freshly delivered in Downloads and awaits a manual tap.
- **Manual install steps on phone:**
  1. Open **Files / Downloads** (or notification if package installer opened).
  2. Tap `Reetu2.0-2.0.26.apk` (or `Reetu2.0-debug.apk`).
  3. If prompted, allow **Install unknown apps** for the Files app.
  4. Tap **Install / Update**. Existing app data/signing line is compatible (same persistent keystore).
  5. Open Reetu2.0 → Settings (top-right gear) → Permissions Center → grant runtime permissions and follow guided steps (Accessibility restricted-setting unlock, overlay, battery unrestricted, DND access, write settings, exact alarms).

## Remaining On-Device Checks
- Confirm install/update succeeds and version shows `2.0.26` (226), then visually verify the Obsidian Gold galaxy core animation (idle/listening/thinking/acting/speaking), single Settings icon HUD, floating orb, and launcher icon.
- Verify voice playback uses Free Girl Voice (Swara / Neerja Expressive / Neerja) with no Android device-TTS fallback, including honest error when offline; and verify optional ElevenLabs voice.
- Verify ColorOS/Realme hardware-dependent flows: brightness range/read-back, QS page-2 tile scanning/tapping, DND/exact-alarm/notification prompts, background-activity-launch follow-ups, streaming TTS, wake-word toggle, provider key setup/failover, call/SMS/WhatsApp compose flows.

## Contacts / Docs
- `docs/reetu2/PRODUCT_SPEC.md`, `UI_DESIGN.md`, `CAPABILITY_MATRIX.md`
- `docs/reetu2/UI_REVIEW.md`, `BRAIN_REVIEW.md`, `OBSIDIAN_GOLD_THEME.md`
- Workflow: `.github/workflows/build-reetu2-apk.yml`
- Branch: `origin/reetu2-build`
