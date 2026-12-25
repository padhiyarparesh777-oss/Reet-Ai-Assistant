# Reetu2.0 — Delivery Report (2026-12-25)

## Release
- Package: `com.reet.reetu2` · App label: `Reetu2.0`
- Version: `2.0.23` (`versionCode 223`)
- Branch: `reetu2-build` · HEAD `9f720eb` (latest code commit; docs commit follows)
- CI run: [51769679833 — Build Reetu2.0 APK](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51769679833) — **success**
- Artifact: `Reetu2-APK` (private workflow artifact; release publish is skipped automatically because preset API keys are baked in)
- Delivered APK on phone Downloads:
  - `Reetu2.0-2.0.23.apk`
  - `Reetu2.0-debug.apk` (same bytes)
  - Size: 84,900,396 bytes (81 MiB)
  - SHA-256: `aa761d5687112fb36305eac85a2d6dd5355900a3c40b186ec115a52848c18e51`
  - Signature: `apksigner verify` passed
    - Signer DN: `CN=Reet AI, OU=Mobile, O=Reet AI, L=Vadodara, ST=Gujarat, C=IN`
    - Certificate SHA-256: `7ec24b0f9c3979930cc17bbed35be9b58a2e41aa74506fa0b75dd4e8087a95e4`

## Verification Completed
- GitHub Actions (JDK 17, Android SDK 36, Gradle 8.14.3):
  - Backend proxy tests: `Ran 20 tests` → `OK`
  - JVM unit tests: 36 `@Test` methods across 5 suites (`AgentLoopAndDeviceTests`, `PhoneActionProtocolTests`, `ProviderChainAndMemoryTests`, `ReetUnitTests`, `ToolCatalogAndActionGateTests`) → passed via `:app:testDebugUnitTest`
  - `:app:assembleDebug` → `BUILD SUCCESSFUL`
  - `apksigner verify --print-certs` passed
  - Verified build env: `REET_VERSION_CODE=223`, `REET_VERSION_NAME=2.0.23`
- Independent review docs merged:
  - `docs/reetu2/UI_REVIEW.md`
  - `docs/reetu2/BRAIN_REVIEW.md`
  - Brain/phone-control fixes merged from `reetu2-brain` (`a0f0a11`), settings/providers/memory/about fixes merged from `reetu2-settings-fix` (`4d5b442`), plus final chat-draft/permission-launcher and boot-receiver/permission cleanup fixes.

## What Is Implemented
- **Voice-first UI:** AMOLED `#05070A` + icy-cyan `#6EE7F2` design, Home HUD orb with states, tap-to-talk floating orb, optional wake word (default OFF), quick-settings tile, chat with structured ActionStep cards/timeline, ConfirmSheet for T2 actions, Chat history, Permissions Center, Settings, Memory, Providers, About.
- **Brain:** deterministic Hinglish/Devanagari/English fast-path (`PhoneActionProtocol`), tool-call `AgentLoopRunner`, `ActionGate` policies (T0/T1 auto, T2 confirm, T3 refuse), confirm/reject parsing, request-session guard against double-send, cancellable requests/drafts preservation on voice turns.
- **Providers:** Free AI → preset Groq → user providers → proxy chain with failover, preset-secret protection, active-model/provider prioritization, Gemini key moved to header, Anthropic turn normalization, streaming cancellation cleanup, key masking/clearing via Android Keystore.
- **Memory/Persona:** Warm Reetu default (`ReetuStyle.WARM`) + optional Crisp Jarvis; local memory only; legacy romantic/default facts purged and never re-seeded; secrets blocked from memory/notes.
- **Phone & settings control:** brightness with real resource range and read-back, volume/ringer/DND, rotation, screen timeout, flashlight, guided Wi-Fi/Bluetooth/data/airplane/hotspot/location quick toggles via Accessibility/Quick Settings + Settings panels, battery/usage settings, notes, reminders (exact/inexact fallback, boot/time-change reschedule, missed-notification honesty), contacts, calls, SMS/WhatsApp compose-only (never silent send), calendar, camera/photo, YouTube/Spotify/app launch, clipboard safe summary, Device Admin lock, torch, etc.
- **Privacy/security:** no root/ADB/Shizuku/privileged bypass, no silent SMS/WhatsApp send, truthful permission/privacy copy, narrow localhost-only cleartext network config, launcher monochrome icon, accessibility config trimmed, unused permissions removed (location/all-files retained because Permissions Center surfaces them).

## Installation Status (Honest)
- The phone currently still has an **older installed build** (`versionCode 210`, installed APK SHA-256 `466c30b53ab207cd9d243b28a94f217a024cc0322a3a6bc4a2ff6b2ecac02fe1`).
- Latest `2.0.23` APK is delivered to phone Downloads, but unattended install from Termux is blocked on this Realme RMX5120 (Android 17, Device Owner `zz.zzz.zzzz`):
  - `pm install -r <path>` → system cannot read FUSE `/storage/...`
  - `pm install -r -S <size>` → `SecurityException: Permission Denial: doCreateSession ... INTERACT_ACROSS_USERS_FULL`
  - `pm install --user 0 -r -S <size>` → `NullPointerException` in `AppOpsService.checkPackage`
  - `/system/bin/am start` → `SecurityException: package=com.android.shell does not belong to uid=10624`
  - Termux `am broadcast` to `ai.antigem/ai.antigem.app.TermuxOpenReceiver` with `file:///storage/emulated/0/Download/Reetu2.0-2.0.23.apk` (`application/vnd.android.package-archive`) was fired to open the system package installer UI; final confirmation requires a user tap.
- **Manual install steps on phone:**
  1. Open **Files / Downloads** (or notification if package installer opened).
  2. Tap `Reetu2.0-2.0.23.apk` (or `Reetu2.0-debug.apk`).
  3. If prompted, allow **Install unknown apps** for the Files app.
  4. Tap **Install / Update**. Existing app data/signing line is compatible (same persistent keystore).
  5. Open Reetu2.0 → Permissions Center → grant runtime permissions and follow guided steps (Accessibility restricted-setting unlock, overlay, battery unrestricted, DND access, write settings, exact alarms).

## Remaining On-Device Checks
- Confirm install/update succeeds and version shows `2.0.23` (223).
- Verify ColorOS/Realme hardware-dependent flows: brightness range/read-back, QS page-2 tile scanning/tapping, DND/exact-alarm/notification prompts, background-activity-launch follow-ups, streaming TTS, wake-word toggle, provider key setup/failover, call/SMS/WhatsApp compose flows.

## Contacts / Docs
- `docs/reetu2/PRODUCT_SPEC.md`, `UI_DESIGN.md`, `CAPABILITY_MATRIX.md`
- `docs/reetu2/UI_REVIEW.md`, `BRAIN_REVIEW.md`
- Workflow: `.github/workflows/build-reetu2-apk.yml`
- Branch: `origin/reetu2-build`
