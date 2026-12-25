# Reetu2.0 — Delivery Report (2026-12-25)

## Release (latest)
- Package: `com.reet.reetu2` · App label: `Reetu2.0`
- Version: `2.0.30` (`versionCode 230`)
- Branch: `reetu2-build` · code commit `3a2608b` (this report is the follow-up docs commit)
- CI run: [51811792023 — Build Reetu2.0 APK](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51811792023) — **success** (workflow run #30)
- Build result: 20 backend tests + all JVM unit tests passed, `:app:assembleDebug` **BUILD SUCCESSFUL in 2m 52s**, `apksigner verify --print-certs` passed
- Build env verified: `REET_VERSION_CODE=230`, `REET_VERSION_NAME=2.0.30`
- Artifact: `Reetu2-APK` (private workflow artifact; public release upload is skipped automatically because preset API keys are baked in)
- Artifact zip: `Reetu2-APK.zip` (artifact id `17859285239`) — 29,275,929 bytes
- APK: `app-debug.apk` — **84,950,171 bytes**
- APK SHA-256: `f2af987a4ab5161b2baf3b2439bc0963239648934feabe08847decee3d0ea544`
- DEX check: `CoreTextureView` present, old `CoreGLSurfaceView` absent; manifest `versionName=2.0.30`, package `com.reet.reetu2`
- Signature: `apksigner verify` passed
  - Signer DN: `CN=Reet AI, OU=Mobile, O=Reet AI, L=Vadodara, ST=Gujarat, C=IN`
  - Certificate SHA-256: `7ec24b0f9c3979930cc17bbed35be9b58a2e41aa74506fa0b75dd4e8087a95e4`
- Delivered APK copies on phone (all SHA-256 `f2af987a...3d0ea544` and 84,950,171 bytes):
  - `/storage/emulated/0/Download/Reetu2.0-2.0.30.apk`
  - `/storage/emulated/0/Download/Reetu2.0-debug.apk`
  - `/storage/emulated/0/Reetu2.0-2.0.30.apk`

### What changed in 2.0.30
- **Root cause of the still-black HUD (2.0.29):** 2.0.29 moved `VoiceHudScreen` outside `AnimatedContent`, but the core still used `GLSurfaceView`/`SurfaceView`. On this Realme/ColorOS device the `SurfaceView`'s separate surface stayed hidden behind the opaque Compose window even though GL was rendering and reporting frames, so the 2-second fallback never appeared and the screen stayed black. Tapping still worked because the Compose click overlay was on top.
- **Switched to TextureView + dedicated EGL ES3 render thread (`CoreTextureView.kt`):** `ReetuOrb` now hosts a `TextureView` backed by `SurfaceTexture`. The render thread creates its own EGL14 ES3 context and window surface on the TextureView, calls the existing `CoreGlRenderer` pipeline, and swaps buffers at ~60 FPS. Because a TextureView draws inside the normal view hierarchy (Compose/HWUI texture), it cannot be hidden behind an opaque window or trapped by a graphics layer. It also pauses/resumes with the lifecycle, switches to on-demand static frames when animations are disabled or Battery Saver + IDLE, and keeps the acting pulse.
- **EGL config:** `CoreTextureView` chooses a window-capable OpenGL ES 3.0 RGBA8888 config (`alpha 8`, `depth 0`, `stencil 0`) with a broader ES3 window fallback. On-device config query confirmed config id 1 (`surf=0x1405`, `rend=0x45`, `rgba=8888`, `depth=0`, `stencil=0`, `visual=0x1`) is available.
- **Health check + guaranteed fallback:** `CoreGlRenderer` is now a plain renderer driven by `CoreTextureView`. On the first frame it reads back the scene FBO (center patch, then full scene if needed) and only reports `onFirstFrame` when actual non-black pixels were rendered. `ReetuOrb` composes **either** the GL TextureView **or** the 3D-projected `CompactParticleCore` Canvas fallback — never both at once — and drops the GL view entirely if no healthy frame arrives within 2 seconds. This guarantees a visible animated core instead of a blank HUD.
- **Retained from 2.0.29/2.0.28:** HUD rendered directly from the root composition when `screen == Screen.HUD` (outside `AnimatedContent`/graphics layers for the orb path); native OpenGL ES 3.0 golden-orange nano-particle core (4,200 organic asymmetric particles, glowing links/filaments/holographic shards, FBO bloom + filmic composite, full 360° X/Y/Z rotation, adaptive 60 FPS tiers, audio RMS/FFT reactivity, smooth idle return); Free Girl Voice / optional ElevenLabs TTS with Android `TextToSpeech` fully removed; minimal HUD with only `Reet Ai` wordmark, Settings gear and centered core.

### Verification completed (2.0.30)
- **CI oracle:** GitHub Actions run #30 green — backend tests, JVM unit tests, `:app:assembleDebug`, and signature verification all passed on commit `3a2608b`.
- **Artifact check:** downloaded artifact APK SHA-256 matches `f2af987a...3d0ea544`; manifest `2.0.30` / `com.reet.reetu2`; DEX contains `CoreTextureView` and not the removed `CoreGLSurfaceView`.
- **On-device GL earlier validated:** Realme RMX5120 `GL_RENDERER=Mali-G615 MC2`, OpenGL ES 3.2, all six shader programs compile/link, offscreen composite produces non-black gold pixels; this phone has ES3 window RGBA8888 config id 1.
- **On-device visual confirmation pending:** install `Reetu2.0-2.0.30.apk`, open Reetu2.0, confirm the golden-orange 3D core is visible and rotating at rest in the center, Settings gear opens Settings, tapping the core toggles listening, and idle/battery-saver static frame behaves.

## Previous Builds
- **2.0.29** (`versionCode 229`), commit `832f8bf`, CI run [51791670059](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51791670059) — success. SHA-256 `0777d193ecf3822a999e8f6b5f0d96b502481ac602970c847ffcbae7f47d45cf`, 84,950,171 bytes. Installed on phone (`base.apk` hash matched; manifest `2.0.29`), but visual check reported the center core still blank/black (the issue 2.0.30 fixes).
- **2.0.28** (`versionCode 228`), CI run [51787891120](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51787891120) — success. SHA-256 `288d4ba0019f9049528b728139534e99c196970be527a04e983d15742bd0e2f9`, 84,933,787 bytes. Added real-time native GLES 3.0 3D golden-orange particle core, audio reactivity, and minimal black HUD. Manually installed and verified on phone before 2.0.29.
- **2.0.26** (`versionCode 226`), CI run [51781045598](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51781045598) — success. SHA-256 `63f77eee0b7cfb9de5de2053093fa87754d3502d12059bfe15498c098da07675`, 84,966,496 bytes. Removed Android Device TTS; Free Girl Voice default; minimal HUD first pass.
- **2.0.25** (`versionCode 225`), CI run [51778554940](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51778554940) — success. SHA-256 `410870a6f610055abae67d1d0e5b5d2d90e9d34b16e6da451fe72f1086f1c183`, 84,999,292 bytes. Obsidian Gold UI revamp.

## Installation Status (Honest)
- **Installed on phone right now:** 2.0.29 (verified earlier: installed `base.apk` SHA-256 `0777d193...f47d45cf`, manifest `2.0.29`).
- **2.0.30 is delivered to phone Downloads, not yet installed/verified visually.** ColorOS File Manager auto-moves installed APKs out of Download into `.FileManagerRecycler` after install, which is why older APKs like 2.0.28/2.0.29 disappear from the Download list once installed; `Reetu2.0-2.0.30.apk` is present in Download now until installed.
- **Manual install steps for 2.0.30:**
  1. Open **Files → Downloads** (or the AntiGem Files view) and tap `Reetu2.0-2.0.30.apk` (or `Reetu2.0-debug.apk`).
  2. Tap **Install / Update** (same persistent signing keystore; app data stays compatible).
  3. Open Reetu2.0 → Home HUD should show the centered golden-orange 3D particle core; tap the gear to confirm Settings opens.
- **Unattended install from Termux remains blocked** on this Realme RMX5120 (Android 17, Device Owner `zz.zzz.zzzz`):
  - `pm install -r <path>` → system cannot read FUSE `/storage/...`
  - `pm install -r -S <size>` → `SecurityException: Permission Denial: doCreateSession ... INTERACT_ACROSS_USERS_FULL`
  - `pm install --user 0 -r -S <size>` → `NullPointerException` in `AppOpsService.checkPackage`
  - `/system/bin/am start` → `SecurityException: package=com.android.shell does not belong to uid=10624`
  - `run-as com.reet.reetu2` → permission denied; Termux `logcat`/`screencap`/`SurfaceFlinger` denied, so visual verification needs the user's report/screenshot.

## Remaining On-Device Checks
- Install 2.0.30 and confirm the center golden-orange 3D particle core is visible and animating at rest on the Home HUD (if GL fails, the `CompactParticleCore` Canvas fallback should now appear after 2 seconds instead of black).
- Confirm Settings gear opens Settings normally and Back returns to HUD, and tapping the core toggles listening/stop states.
- Verify full 3D behavior on the real GPU: organic asymmetric shape/no fixed ring or circle, full 360° X/Y/Z rotation, glowing interconnections/filaments/shards, bloom on pure black, 60 FPS adaptive pacing, idle/listening/thinking/acting/speaking reactions, smooth return to idle with no jump/freeze/flicker/reset.
- Verify live microphone RMS reactivity while listening and TTS `Visualizer` waveform/FFT reactivity while speaking (and speech-cadence fallback if Visualizer is unavailable), plus Free Girl Voice playback and honest offline errors.
- Verify the floating overlay orb 3D particle rendering/drag/menu and compact 72dp About ornament, launcher icon, and ColorOS/Realme hardware-dependent flows: brightness range/read-back, QS page-2 tile scanning/tapping, DND/exact-alarm/notification prompts, background-activity-launch follow-ups, streaming TTS, wake-word toggle, provider key setup/failover, call/SMS/WhatsApp compose flows.

## What Is Implemented
- **Voice-first UI (Obsidian Gold + real-time 3D particle core):** pure AMOLED `#000000` black + monochrome white/grey chrome with a real-time OpenGL ES 3.0 golden-orange nano-particle energy core (4,200 particles, organic asymmetric living-galaxy geometry, glowing interconnections/filaments/holographic shards, full 360° X/Y/Z rotation, audio amplitude/frequency reactivity, adaptive 60 FPS quality, smooth idle return) in `CoreGlRenderer` / `CoreTextureView` / `ReetuOrb`, with matching 3D-projected native Canvas `ReetuOrbOverlayView` for the floating orb and `CompactParticleCore` for small ornaments + GL fallback; monochrome adaptive launcher and status icons; floating menu near-black with gold Talk row. Minimal Home HUD shows only `Reet Ai` wordmark, Settings gear and the large centered core; errors/banners via transient Toasts; `ConfirmSheet` for T2 actions remains. Includes tap-to-talk floating orb, optional wake word (default OFF), quick-settings tile, chat with structured ActionStep cards/timeline, Chat history, Permissions Center, Settings, Memory, Providers, About. See `docs/reetu2/OBSIDIAN_GOLD_THEME.md`.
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
