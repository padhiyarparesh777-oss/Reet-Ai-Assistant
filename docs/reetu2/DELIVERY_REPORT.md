# Reetu2.0 — Delivery Report (2026-12-25)

## Release (latest)
- Package: `com.reet.reetu2` · App label: `Reetu2.0`
- Version: `2.0.29` (`versionCode 229`)
- Branch: `reetu2-build` · code commit `832f8bf` (this report is the follow-up docs commit)
- CI run: [51791670059 — Build Reetu2.0 APK](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51791670059) — **success** (run #29)
- Build result: 20 backend tests + all JVM unit tests passed, `:app:assembleDebug` **BUILD SUCCESSFUL** (3m 40s), `apksigner verify --print-certs` passed
- Build env verified: `REET_VERSION_CODE=229`, `REET_VERSION_NAME=2.0.29`
- Artifact: `Reetu2-APK` (private workflow artifact; public release upload is skipped automatically because preset API keys are baked in)
- Artifact zip: `Reetu2-APK.zip` — 29,271,034 bytes
- APK: `app-debug.apk` — **84,950,171 bytes**
- APK SHA-256: `0777d193ecf3822a999e8f6b5f0d96b502481ac602970c847ffcbae7f47d45cf`
- Signature: `apksigner verify` passed
  - Signer DN: `CN=Reet AI, OU=Mobile, O=Reet AI, L=Vadodara, ST=Gujarat, C=IN`
  - Certificate SHA-256: `7ec24b0f9c3979930cc17bbed35be9b58a2e41aa74506fa0b75dd4e8087a95e4`
- Delivered APK copies on phone (all SHA-256 `0777d193...f47d45cf` and 84,950,171 bytes):
  - `/storage/emulated/0/Download/Reetu2.0-2.0.29.apk`
  - `/storage/emulated/0/Download/Reetu2.0-debug.apk` (updated to latest)
  - `/storage/emulated/0/Reetu2.0-2.0.29.apk`

### What changed in 2.0.29
- **HUD GL core visibility fix (root cause):** `MainActivity` previously hosted `VoiceHudScreen` (and its `GLSurfaceView` particle core) inside `AnimatedContent`. `AnimatedContent` wraps its content in a Compose `graphicsLayer`/`RenderNode`; `SurfaceView.draw()`'s `canvas.punchHole(...)` only cleared that layer while the window's opaque black background still covered the separate GL surface behind the window, leaving the HUD pure black. `VoiceHudScreen` is now rendered directly from the root `Box` when `screen == Screen.HUD`, outside `AnimatedContent` and all Compose graphics layers. Non-HUD pushed screens keep their animated transitions.
- **Opaque ES3 EGL config chooser:** `CoreGLSurfaceView` now uses `CoreEglConfigChooser` to pick a window-capable OpenGL ES 3.0 RGBX_8888 config (alpha 0, depth 0, stencil 0) with a broader ES3 window fallback, instead of forcing an RGBA8888 config. On-device query on this phone confirmed config id 7 (`surf=0x1405`, `rend=0x45`, `rgba=8880`, `depth=0`, `stencil=0`, `visual=0x2`) is available.
- **GL health / guaranteed-visible fallback:** `CoreGlRenderer.renderFrame()` now returns whether a full composite frame actually rendered and invokes `onFirstFrame` once per context; `CoreGLSurfaceView` forwards it to `ReetuOrb`. If no first frame arrives within 2 seconds, `ReetuOrb` shows the 3D-projected `CompactParticleCore` Canvas fallback so the HUD can never remain without a core; the fallback hides automatically once GL is healthy.
- **Retained 2.0.28 work:** native OpenGL ES 3.0 3D core (4,200 organic asymmetric particles, glowing links/filaments/shards, FBO bloom/filmic composite, full 360° X/Y/Z rotation, audio RMS/FFT reactivity, adaptive 60 FPS quality), 10 GLSL ES 3.00 shaders validated with `glslangValidator`, live Free Girl Voice / optional ElevenLabs, and the earlier `glBufferData` byte-size fix (`3104011`).

### Verification completed (2.0.29)
- **Installed on phone:** package manager path `com.reet.reetu2` → `/data/app/~~hDCqasNWjkOyDqSXRBCurQ==/com.reet.reetu2-cPsUzMI6tfSn8jWs08RRuA==/base.apk`, size 84,950,171 bytes, SHA-256 `0777d193...f47d45cf` (identical to the 2.0.29 build), AndroidManifest `versionName=2.0.29`, package `com.reet.reetu2`.
- **CI oracle:** GitHub Actions (JDK 17, Android SDK 36, Gradle 8.14.3) completed green on run #29; all backend + JVM tests passed and the signed APK verified.
- **On-device GPU/GL validation (Termux EGL harness against `libEGL.so`/`libGLESv3.so`):** EGL initialized, `GL_VENDOR=ARM`, `GL_RENDERER=Mali-G615 MC2`, `GL_VERSION=OpenGL ES 3.2 v1.r44p1-01eac0.ed1fb6cfc1040479b92ddf50a952e57c`, all six GL programs compile/link, FBO complete, and an offscreen particle composite produced non-black golden pixels.
- **On-device visual confirmation still pending:** open Reetu2.0 and confirm the 3D core is visible and animating at rest on the Home HUD, Settings opens cleanly, and the core reacts to tap/voice states. (This is the check the layer fix targets.)

## Previous Builds
- **2.0.28** (`versionCode 228`), CI run [51787891120](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51787891120) — success. SHA-256 `288d4ba0019f9049528b728139534e99c196970be527a04e983d15742bd0e2f9`, 84,933,787 bytes. Added real-time native GLES 3.0 3D golden-orange particle core, audio reactivity, and minimal black HUD. Manually installed and verified on phone before 2.0.29 replaced it.
- **2.0.26** (`versionCode 226`), CI run [51781045598](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51781045598) — success. SHA-256 `63f77eee0b7cfb9de5de2053093fa87754d3502d12059bfe15498c098da07675`, 84,966,496 bytes. Removed Android Device TTS; Free Girl Voice default; minimal HUD first pass.
- **2.0.25** (`versionCode 225`), CI run [51778554940](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51778554940) — success. SHA-256 `410870a6f610055abae67d1d0e5b5d2d90e9d34b16e6da451fe72f1086f1c183`, 84,999,292 bytes. Obsidian Gold UI revamp.

## Installation Status (Honest)
- **2.0.29 is installed on the phone** (installed `base.apk` hash and manifest version verified above).
- Unattended install from Termux remains blocked on this Realme RMX5120 (Android 17, Device Owner `zz.zzz.zzzz`):
  - `pm install -r <path>` → system cannot read FUSE `/storage/...`
  - `pm install -r -S <size>` → `SecurityException: Permission Denial: doCreateSession ... INTERACT_ACROSS_USERS_FULL`
  - `pm install --user 0 -r -S <size>` → `NullPointerException` in `AppOpsService.checkPackage`
  - `/system/bin/am start` → `SecurityException: package=com.android.shell does not belong to uid=10624`
- **Manual install steps for future builds on phone:**
  1. Open **Files / Downloads** (or notification if package installer opened) and tap `Reetu2.0-2.0.29.apk` (or the next version's APK / `Reetu2.0-debug.apk`).
  2. If prompted, allow **Install unknown apps** for the Files app.
  3. Tap **Install / Update** (same persistent signing keystore; app data stays compatible).
  4. Open Reetu2.0 → Settings (top-right gear) → Permissions Center → grant runtime permissions and follow guided steps (Accessibility restricted-setting unlock, overlay, battery unrestricted, DND access, write settings, exact alarms).

## Remaining On-Device Checks
- Confirm the 3D golden-orange particle core is visible and animating at rest on the Home HUD (2.0.29 layer fix), Settings opens normally from the gear, and the core's tap/voice states work. Verify the fallback is not needed when GL is healthy.
- Verify full 3D behavior on the real GPU: organic asymmetric shape/no fixed ring or circle, full 360° X/Y/Z rotation, glowing interconnections/filaments/shards, bloom on pure black, 60 FPS adaptive pacing, idle/listening/thinking/acting/speaking reactions, smooth return to idle with no jump/freeze/flicker/reset.
- Verify live microphone RMS reactivity while listening and TTS `Visualizer` waveform/FFT reactivity while speaking (and speech-cadence fallback if Visualizer is unavailable), plus Free Girl Voice playback and honest offline errors.
- Verify the floating overlay orb 3D particle rendering/drag/menu and compact 72dp About ornament, launcher icon, and ColorOS/Realme hardware-dependent flows: brightness range/read-back, QS page-2 tile scanning/tapping, DND/exact-alarm/notification prompts, background-activity-launch follow-ups, streaming TTS, wake-word toggle, provider key setup/failover, call/SMS/WhatsApp compose flows.

## What Is Implemented
- **Voice-first UI (Obsidian Gold + real-time 3D particle core):** pure AMOLED `#000000` black + monochrome white/grey chrome with a real-time OpenGL ES 3.0 golden-orange nano-particle energy core (4,200 particles, organic asymmetric living-galaxy geometry, glowing interconnections/filaments/holographic shards, full 360° X/Y/Z rotation, audio amplitude/frequency reactivity, adaptive 60 FPS quality, smooth idle return) in `CoreGlRenderer` / `ReetuOrb`, with matching 3D-projected native Canvas `ReetuOrbOverlayView` for the floating orb and `CompactParticleCore` for small ornaments + GL fallback; monochrome adaptive launcher and status icons; floating menu near-black with gold Talk row. Minimal Home HUD shows only `Reet Ai` wordmark, Settings gear and the large centered core; errors/banners via transient Toasts; `ConfirmSheet` for T2 actions remains. Includes tap-to-talk floating orb, optional wake word (default OFF), quick-settings tile, chat with structured ActionStep cards/timeline, Chat history, Permissions Center, Settings, Memory, Providers, About. See `docs/reetu2/OBSIDIAN_GOLD_THEME.md`.
- **Voice:** Free Girl Voice (online female Hindi+English via Edge neural voices; default) + optional ElevenLabs female voices; Android Device TTS fully removed with honest synthesis-error reporting; TTS `Visualizer` waveform/FFT feeds the core. Audio attachments support Whisper transcription (separate from TTS).
- **Brain:** deterministic Hinglish/Devanagari/English fast-path (`PhoneActionProtocol`), tool-call `AgentLoopRunner`, `ActionGate` policies (T0/T1 auto, T2 confirm, T3 refuse), confirm/reject parsing, request-session guard against double-send, cancellable requests/drafts preservation on voice turns.
- **Providers:** Free AI → preset Groq → user providers → proxy chain with failover, preset-secret protection, active-model/provider prioritization, Gemini key moved to header, Anthropic turn normalization, streaming cancellation cleanup, key masking/clearing via Android Keystore.
- **Memory/Persona:** Warm Reetu default (`ReetuStyle.WARM`) + optional Crisp Jarvis; local memory only; legacy romantic/default facts purged and never re-seeded; secrets blocked from memory/notes.
- **Phone & settings control:** brightness with real resource range and read-back, volume/ringer/DND, rotation, screen timeout, flashlight, guided Wi-Fi/Bluetooth/data/airplane/hotspot/location quick toggles via Accessibility/Quick Settings + Settings panels, battery/usage settings, notes, reminders (exact/inexact fallback, boot/time-change reschedule, missed-notification honesty), contacts, calls, SMS/WhatsApp compose-only (never silent send), calendar, camera/photo, YouTube/Spotify/app launch, clipboard safe summary, Device Admin lock, torch, etc.
- **Privacy/security:** no root/ADB/Shizuku/privileged bypass, no silent SMS/WhatsApp send, truthful permission/privacy copy, narrow localhost-only cleartext network config, launcher monochrome icon, accessibility config trimmed, unused permissions removed (location/all-files retained because Permissions Center surfaces them).

## Contacts / Docs
- `docs/reetu2/PRODUCT_SPEC.md`, `UI_DESIGN.md`, `CAPABILITY_MATRIX.md`
- `docs/reetu2/UI_REVIEW.md`, `BRAIN_REVIEW.md`, `OBSIDIAN_GOLD_THEME.md`
- Workflow: `.github/workflows/build-reetu2-apk.yml`
- Branch: `origin/reetu2-build`
