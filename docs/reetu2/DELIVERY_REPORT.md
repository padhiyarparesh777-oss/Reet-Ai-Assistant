# Reetu2.0 — Delivery Report (2026-12-25)

## Release (latest)
- Package: `com.reet.reetu2` · App label: `Reetu2.0`
- Version: `2.0.28` (`versionCode 228`)
- Branch: `reetu2-build` · code commits `0c3655f` + `3104011` (docs commits `8020bba` and this report follow)
- CI run: [51786629021 — Build Reetu2.0 APK](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51786629021) — **success** (run #28)
- Artifact: `Reetu2-APK` (private workflow artifact; public release upload is skipped automatically because preset API keys are baked in)
- Delivered APK on phone Downloads:
  - `Reetu2.0-2.0.28.apk`
  - `Reetu2.0-debug.apk` (same bytes)
  - Size: 84,933,787 bytes (~81 MiB)
  - SHA-256: `288d4ba0019f9049528b728139534e99c196970be527a04e983d15742bd0e2f9`
  - Signature: `apksigner verify` passed
    - Signer DN: `CN=Reet AI, OU=Mobile, O=Reet AI, L=Vadodara, ST=Gujarat, C=IN`
    - Certificate SHA-256: `7ec24b0f9c3979930cc17bbed35be9b58a2e41aa74506fa0b75dd4e8087a95e4`
- APK dex spot-check confirmed the new `CoreGlRenderer`, `OrbAudioBus`, `CoreAudioAnalysis`, `ReetuOrbOverlayView`, and `VoiceHudScreen` classes are present.

### What changed in 2.0.28
- **Real-time 3D golden-orange nano-particle energy core (native OpenGL ES 3.0):** new `CoreGlRenderer`, `CoreShaders`, `ParticleCoreGeometry`, `CoreReactionModel`, `ParticleCoreQuality`, `CoreGLSurfaceView` replace the old 2D `GalaxyCoreRenderer`.
  - 4,200 deterministic particles in an organic asymmetric living-galaxy shape — 7 lumpy anisotropic lobes, 5 uneven curved 3D tendril arms (different starts/lengths/wind/tilts), dense white-hot core knot, outer wisps biased to lobes, bright hero shards and low-frequency organic warp; radii bounded ≤ 1.18, no rings, circles, spheres or perfect orbits.
  - Glowing interconnections (~3.7k neighbour links sorted by max endpoint for exact adaptive prefixes), 9 curved 3D energy filaments with travelling pulses, and ~116 barycentric holographic shards.
  - Ten GLSL ES 3.00 shaders (all validated with `glslangValidator`): shared `coreDisplace` turbulence/breathing and `coreRamp` ember→amber→gold→cream heat palette; additive point sprites (3 glyph kinds, point size clamped to `GL_ALIASED_POINT_SIZE_RANGE`), flowing lines, edge-lit shards.
  - Additive scene into an RGBA8 offscreen FBO → bright-pass threshold → separable 9-tap Gaussian bloom ping-pong (1–2 iterations) → filmic exposure/tone-map composite at full screen resolution on pure `#000000` black.
  - Full 360° X/Y/Z accumulated object rotation with perspective camera (`FOV 40°`, `CAMERA_Z 4.1`); idle keeps constant rotation, shimmer, twinkle and shifting silhouette.
- **Live audio reactivity:** `SpeechInput` publishes normalized mic RMS to thread-safe `OrbAudioBus` while listening; `TtsPlayer` attaches an Android `Visualizer` to its `MediaPlayer` session and publishes real waveform RMS + FFT bands via `CoreAudioAnalysis` while speaking (cleaned up on pause/completion/error/shutdown; speech-cadence fallback when Visualizer is unavailable). `CoreReactionModel` applies frame-rate-independent attack/release envelopes: listening/speaking expand/contract, vibrate, pulse, glow and rotate faster with intensity; transitions and idle return decay smoothly with no jump, freeze, flicker or reset.
- **Adaptive 60 FPS:** `CoreQualityGovernor` measures smoothed frame pacing and steps HIGH → MEDIUM → LOW (particle fraction 1.00/0.78/0.58, line fraction 1.00/0.80/0.58, render scale 0.86/0.72/0.60, bloom 2/2/1 iterations; LOW still draws >2,000 particles) with cooldowns, recovering on sustained fast frames. Battery Saver in IDLE or disabled animations render a deterministic still frame (`RENDERMODE_WHEN_DIRTY`, `STATIC_TIME = 4.2f`); state changes update the still frame and resume motion when active.
- **Minimal Home HUD:** pure black canvas (`navigationBarsPadding`) with only a top-left **`Reet Ai`** wordmark (white with golden `Ai`; tap opens Chat), a top-right minimal **Settings** gear, and one large centered 3D core (`min(maxWidth - 32dp, maxHeight × 0.74)`, clamped 120–560dp; tap to talk / stop listening / stop speaking / cancel thinking or acting). Removed state label, transcript line, mic button, Open-chat button, quick chips, permission pill, cards and persistent banners; errors/banners surface as transient `Toast`s. Pending-action `ConfirmSheet`, mic-permission flow, auto-listen/stop bus, local acting/haptics and orb reducer are preserved.
- **Floating overlay + compact orb:** `ReetuOrbOverlayView` rewritten as an organic 3D-projected Canvas particle cloud (420-particle subset + batched glowing neighbour links, shared geometry/reaction model, full X/Y/Z rotation, live `OrbAudioBus` snapshot, soft radial dark halo only — no rings/arcs/ticks/circles), preserving `setOrbState`/`stopAnimations` and the service touch contract. `ReetuOrb` uses OpenGL for HUD sizes ≥ 110dp and `CompactParticleCore` (Compose Canvas 3D projection) for small instances such as About's 72dp ornament.
- **Removed obsolete files:** `GalaxyCoreRenderer.kt`, `StateLabel.kt`, `TranscriptLine.kt`.
- **Tests/docs:** added 5 JVM tests (audio analysis, reaction smoothing/decay, quality governor pacing, geometry determinism/bounds/asymmetry, thousands + adaptive prefixes); updated README, PRODUCT_SPEC, UI_DESIGN, UI_REVIEW, CAPABILITY_MATRIX, OBSIDIAN_GOLD_THEME.

## Verification Completed (2.0.28)
- GitHub Actions (JDK 17, Android SDK 36, Gradle 8.14.3):
  - Backend proxy tests: `Ran 20 tests` → `OK`
  - JVM unit tests: 42 `@Test` methods across 5 suites (`AgentLoopAndDeviceTests`, `PhoneActionProtocolTests`, `ProviderChainAndMemoryTests`, `ReetUnitTests`, `ToolCatalogAndActionGateTests`) → passed via `:app:testDebugUnitTest`
  - `:app:assembleDebug` → `BUILD SUCCESSFUL` in 2m 54s
  - `apksigner verify --print-certs` passed
  - Verified build env: `REET_VERSION_CODE=228`, `REET_VERSION_NAME=2.0.28`
- All 10 GLSL ES 3.00 shaders validated with `glslangValidator` (vertex/fragment pairs).
- Geometry/audio/reaction/quality logic traced and covered by JVM tests; CI compile/test is the build oracle (no local Android SDK/Gradle on device).
- Earlier CI run #27 failed on one Kotlin compile error (`glBufferData` overload); fixed in `3104011` by passing the byte size to the GLES20/30 4-argument binding, and run #28 is green.

## Previous Build (2.0.26)
- Version `2.0.26` (`versionCode 226`), CI run [51781045598](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51781045598) — success.
- Delivered as `Reetu2.0-2.0.26.apk`; size 84,966,496 bytes; SHA-256 `63f77eee0b7cfb9de5de2053093fa87754d3502d12059bfe15498c098da07675`.
- Android Device TTS removed, Free Girl Voice default (Swara / Neerja Expressive / Neerja), optional ElevenLabs fallback; minimal HUD first pass.

## Previous Build (2.0.25)
- Version `2.0.25` (`versionCode 225`), CI run [51778554940](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51778554940) — success.
- Delivered as `Reetu2.0-2.0.25.apk`; size 84,999,292 bytes; SHA-256 `410870a6f610055abae67d1d0e5b5d2d90e9d34b16e6da451fe72f1086f1c183`.
- Independent review docs merged (`UI_REVIEW.md`, `BRAIN_REVIEW.md`); Obsidian Gold UI revamp committed in `3277f72` / `62392b0`.

## What Is Implemented
- **Voice-first UI (Obsidian Gold + real-time 3D particle core):** pure AMOLED `#000000` black + monochrome white/grey chrome with a real-time OpenGL ES 3.0 golden-orange nano-particle energy core (4,200 particles, organic asymmetric living-galaxy geometry, glowing interconnections/filaments/holographic shards, full 360° X/Y/Z rotation, audio amplitude/frequency reactivity, adaptive 60 FPS quality, smooth idle return) in `CoreGlRenderer` / `ReetuOrb`, with matching 3D-projected native Canvas `ReetuOrbOverlayView` for the floating orb and `CompactParticleCore` for small ornaments; monochrome adaptive launcher and status icons; floating menu near-black with gold Talk row. Minimal Home HUD shows only `Reet Ai` wordmark, Settings gear and the large centered core; errors/banners via transient Toasts; `ConfirmSheet` for T2 actions remains. Includes tap-to-talk floating orb, optional wake word (default OFF), quick-settings tile, chat with structured ActionStep cards/timeline, Chat history, Permissions Center, Settings, Memory, Providers, About. See `docs/reetu2/OBSIDIAN_GOLD_THEME.md`.
- **Voice:** Free Girl Voice (online female Hindi+English via Edge neural voices; default) + optional ElevenLabs female voices; Android Device TTS fully removed with honest synthesis-error reporting; TTS `Visualizer` waveform/FFT feeds the core. Audio attachments support Whisper transcription (separate from TTS).
- **Brain:** deterministic Hinglish/Devanagari/English fast-path (`PhoneActionProtocol`), tool-call `AgentLoopRunner`, `ActionGate` policies (T0/T1 auto, T2 confirm, T3 refuse), confirm/reject parsing, request-session guard against double-send, cancellable requests/drafts preservation on voice turns.
- **Providers:** Free AI → preset Groq → user providers → proxy chain with failover, preset-secret protection, active-model/provider prioritization, Gemini key moved to header, Anthropic turn normalization, streaming cancellation cleanup, key masking/clearing via Android Keystore.
- **Memory/Persona:** Warm Reetu default (`ReetuStyle.WARM`) + optional Crisp Jarvis; local memory only; legacy romantic/default facts purged and never re-seeded; secrets blocked from memory/notes.
- **Phone & settings control:** brightness with real resource range and read-back, volume/ringer/DND, rotation, screen timeout, flashlight, guided Wi-Fi/Bluetooth/data/airplane/hotspot/location quick toggles via Accessibility/Quick Settings + Settings panels, battery/usage settings, notes, reminders (exact/inexact fallback, boot/time-change reschedule, missed-notification honesty), contacts, calls, SMS/WhatsApp compose-only (never silent send), calendar, camera/photo, YouTube/Spotify/app launch, clipboard safe summary, Device Admin lock, torch, etc.
- **Privacy/security:** no root/ADB/Shizuku/privileged bypass, no silent SMS/WhatsApp send, truthful permission/privacy copy, narrow localhost-only cleartext network config, launcher monochrome icon, accessibility config trimmed, unused permissions removed (location/all-files retained because Permissions Center surfaces them).

## Installation Status (Honest)
- The phone currently still has an **older installed build** (`versionCode 210`, installed APK SHA-256 `466c30b53ab207cd9d243b28a94f217a024cc0322a3a6bc4a2ff6b2ecac02fe1`).
- Latest `2.0.28` APK is delivered to phone Downloads, but unattended install from Termux is blocked on this Realme RMX5120 (Android 17, Device Owner `zz.zzz.zzzz`):
  - `pm install -r <path>` → system cannot read FUSE `/storage/...`
  - `pm install -r -S <size>` → `SecurityException: Permission Denial: doCreateSession ... INTERACT_ACROSS_USERS_FULL`
  - `pm install --user 0 -r -S <size>` → `NullPointerException` in `AppOpsService.checkPackage`
  - `/system/bin/am start` → `SecurityException: package=com.android.shell does not belong to uid=10624`
  - Termux `am broadcast` to `ai.antigem/ai.antigem.app.TermuxOpenReceiver` was previously fired with an older APK to open the system package installer UI; that install was never confirmed. The `2.0.28` APK is freshly delivered in Downloads and awaits a manual tap.
- **Manual install steps on phone:**
  1. Open **Files / Downloads** (or notification if package installer opened).
  2. Tap `Reetu2.0-2.0.28.apk` (or `Reetu2.0-debug.apk`).
  3. If prompted, allow **Install unknown apps** for the Files app.
  4. Tap **Install / Update**. Existing app data/signing line is compatible (same persistent keystore).
  5. Open Reetu2.0 → Settings (top-right gear) → Permissions Center → grant runtime permissions and follow guided steps (Accessibility restricted-setting unlock, overlay, battery unrestricted, DND access, write settings, exact alarms).

## Remaining On-Device Checks
- Confirm install/update succeeds and version shows `2.0.28` (228), then visually verify the 3D particle core on the real GPU: organic asymmetric 3D rotation on all axes (no ring/circle/orbit), glowing interconnections, bloom on pure black, 60 FPS adaptive pacing, idle/listening/thinking/acting/speaking reactions, smooth return to idle with no jump/freeze/flicker/reset, and the minimal HUD (`Reet Ai` wordmark, Settings gear, core only).
- Verify live microphone RMS reactivity while listening and TTS `Visualizer` waveform/FFT reactivity while speaking (and speech-cadence fallback if Visualizer is unavailable), plus Free Girl Voice playback with no Android device-TTS fallback and honest offline errors.
- Verify the floating overlay orb 3D particle rendering/drag/menu and compact 72dp About ornament, launcher icon, and ColorOS/Realme hardware-dependent flows: brightness range/read-back, QS page-2 tile scanning/tapping, DND/exact-alarm/notification prompts, background-activity-launch follow-ups, streaming TTS, wake-word toggle, provider key setup/failover, call/SMS/WhatsApp compose flows.

## Contacts / Docs
- `docs/reetu2/PRODUCT_SPEC.md`, `UI_DESIGN.md`, `CAPABILITY_MATRIX.md`
- `docs/reetu2/UI_REVIEW.md`, `BRAIN_REVIEW.md`, `OBSIDIAN_GOLD_THEME.md`
- Workflow: `.github/workflows/build-reetu2-apk.yml`
- Branch: `origin/reetu2-build`
