# Reetu2.0 — Delivery Report (2026-12-26)

## Release (latest)
- Package: `com.reet.reetu2` · App label: `Reetu2.0`
- Version: `2.0.40` (`versionCode 240`)
- Branch: `reetu2-build` · code commits `f732cf7` (feature) + `1c488d4` (test fix); this report is the follow-up docs commit
- CI run: [51917084932 — Build Reetu2.0 APK](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51917084932) — **success** (workflow run #40; build step 3m 16s, job 3m 54s); Validate Dataset & Config run [51917089915](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51917089915) — success
- Previous attempt: run #39 (`f732cf7`, [51916566978](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51916566978)) failed only one JVM label assertion (`en-US-AriaNeural` expected the word "Professional"); fixed in `1c488d4` and full run #40 is green.
- Build result: 20 backend tests + all JVM unit tests passed (including new voice list/pitch migration and free-default provider chain tests), `:app:assembleDebug` **BUILD SUCCESSFUL**, `apksigner verify --print-certs` passed
- Build env verified: `REET_VERSION_CODE=240`, `REET_VERSION_NAME=2.0.40`
- Artifact: `Reetu2-APK` (private workflow artifact, id `17900256657`; public release upload skipped automatically because preset API keys are baked in — skip check covers Groq, ElevenLabs and Fish Audio)
- Artifact zip: 30,435,192 bytes · SHA-256 `94c0b20eda93d9ccabc4c3679b00693fcf7379094e270763a874eb7509afdcc8` (saved as `reetu240/artifact.zip`)
- APK: `app-debug.apk` — **86,898,042 bytes**
- APK SHA-256: `356113498cb93c468bd8cb6927f4f3b003dbb1fdc7b50e4609596f206fef0fa2`
- Manifest check: package `com.reet.reetu2`, `versionCode=240`, `versionName=2.0.40`, `minSdk=33`, `targetSdk=36`
- Permission / service check: `FOREGROUND_SERVICE_MICROPHONE` present; `ReetFloatingPetService` `foregroundServiceType=0x40000080` (`specialUse|microphone`), `exported=false`, special-use subtype property present
- DEX check: six `EDGE_FEMALE_VOICES` and neutral pitch default/migrations (`voice_pitch_default_migrated`, `free_default_migrated`), default model `free::openai-fast`, `Free Pro Female Voice` labels present; Fish Audio engine retained (`api.fish.audio/v1/tts`, `fish_audio_api_key`); old Android `TextToSpeech` absent (`0` matches)
- Signature: `apksigner verify` passed in CI (persistent release keystore; signer cert SHA-256 `7ec24b0f9c3979930cc17bbed35be9b58a2e41aa74506fa0b75dd4e8087a95e4`)
- Delivered APK copies on phone (SHA-256 `35611349...ef0fa2`, 86,898,042 bytes):
  - `/storage/emulated/0/Download/Reetu2.0-2.0.40.apk`
  - `/storage/emulated/0/Reetu2.0-2.0.40.apk`

### What changed in 2.0.40
- **Professional free female voice (online, no key):** default voice engine renamed **Free Pro Female Voice (Hindi + English)** and expanded to six free Edge neural female voices: default `hi-IN-SwaraNeural` (professional Hindi + Hinglish female), `en-IN-NeerjaNeural` (professional Indian English), `en-IN-NeerjaExpressiveNeural` (warm Indian English), `en-US-AriaNeural`, `en-US-JennyNeural` and `en-GB-HollieNeural`. Default pitch dropped from legacy cute `1.15×` to neutral `1.0×`; untouched legacy `1.15` migrates once to `1.0` while explicit user pitch values are preserved. Voice labels, privacy copy and tests updated.
- **No Android default TTS:** Android `TextToSpeech` was already removed and stays fully absent; playback is online-only via Edge free female voices, optional ElevenLabs, or Fish Audio (S3 Pro Free), with honest synthesis errors and no offline device fallback.
- **Free AI model made default:** `activeModelKey` now defaults to keyless **Free AI** `free::openai-fast` (Pollinations OpenAI-compatible endpoint, with automatic Hugging Face Llama 3.2 3B / Gemma 2 2B Gradio fallback). Untouched legacy Groq default (`groq::openai/gpt-oss-20b`) migrates once to the free default; explicit user model choices are preserved. Groq GPT-OSS 20B with preset key stays next in failover order, followed by user providers. Provider chain tests updated.
- **Web/live verification (2026-12-26):** checked free voice/model options online and tested the live endpoints — Edge TTS HF Space `/gradio_api/info` lists 310 voices including all six selected (`hi-IN-SwaraNeural` sample returned `audio/mpeg`, 42,480 bytes, HTTP 200); Pollinations free endpoint `https://text.pollinations.ai/openai` returned HTTP 200 SSE and completed `OK` (response model field `FW-Nemotron-Lightning-3.5-30B-A3B` on the anonymous free tier); Groq free-tier `openai/gpt-oss-20b` remains configured as automatic fallback.

### Recent builds (2.0.35–2.0.38)
- **2.0.38** (`versionCode 238`), commit `20edf41`, CI run [51913521938](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51913521938) — success. Added Fish Audio TTS engine (S3 Pro Free, preset key, user key save/clear, fallback Fish → Edge → ElevenLabs when keyed, honest errors, MP3 validation, tests); docs follow-up `bee5abd`. Artifact id `17898319840` (30,434,441 bytes); APK 86,898,042 bytes, SHA-256 `cd5ef5108ba871f676c9c95c3b0a3d479125576193922e7c5bdec142d2978742`.
- **2.0.37** (`versionCode 237`), commit `5e9c0bf`, CI run [51908407225](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51908407225) — success. Added Reet floating icon/sticker character, animation, adjustable settings, overlay/caption/UI/theme refinements. Artifact id `17896861872` (30,416,191 bytes); APK 86,832,510 bytes, SHA-256 `e48d6f218f620e01962532589e38a73d6d18a30f940468129e7a1da880b0f30f`.
- **2.0.36** (`versionCode 236`), commit `3ba2b71`, CI run [51896432476](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51896432476) — success. QA lint/security fixes, continuous voice loop, silent mic, fast BAL app launch, orb-attached overlay, expanded `ScreenVisionAndAgentTests`. Artifact id `17892400229` (29,544,516 bytes).
- **2.0.35** (`versionCode 235`), commit `8c00581`, CI run [51842099500](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51842099500) — success. Real-time screen vision, multimodal tool routing, state verification, interactive overlay, 8-state HUD console. Artifact id `17871060848` (29,503,705 bytes).

### 2.0.34 highlights (retained)
QA review of 2.0.33 found 10 reliability issues; all 10 were addressed in 2.0.34:
1. Notification Stop cancels headless listening, pending/in-flight TTS and chat requests, resets counters, publishes `Ruk gaya.` caption, and only asks foreground Compose HUD to stop when app is foreground.
2. Shared pure `OrbCaptionPolicy` prevents stale caption resurrection; captions stay only while active/streaming/transcribing/awaiting reply/speaking and expire 10s after last update.
3. Android 14–16 foreground-service contract satisfied: `startForeground` before stop; background mic listening gated on accepted microphone FGS type (no retry loop on SPECIAL_USE fallback); removed `startForegroundService` from `MainActivity.ON_STOP`.
4. Hide/restart race fixed via start generation/latest startId checks; newer start cancels hide job and restores overlay.
5. Dual ViewModel/speech cancel safety: headless VM disables captions/TTS while foreground; foreground transition stops speech, cancels pending synthesis via `SpeechRequestGate`, tracks `speakMessage` jobs; `ChatViewModel.stop()` stops speech too.
6. Mic conflict handling pauses listening during calls/other recordings (`AudioManager.mode != MODE_NORMAL`), excluding our own voice-recognition session while active/pending, resumes after grace.
7. Background orb tap starts one-shot in-place listen (interrupting TTS/in-flight turn, bypassing cooldown); blocked foreground launch shows tappable fallback notification + toast after ~1.5s; ColorOS guidance added.
8. Overlay captions shown only in background (suppressed when any Reetu screen foreground, locked or screen off); biometric lock clears caption bus; stale conversation IDs verified against DB.
9. Overlay orb animations respect app animations setting, system animator scale, screen off/lock and battery-saver idle; settles static frame on stop.
10. Added `OverlayVoicePolicyTests`, `FloatingOrbLifecyclePolicy`, `SpeechRequestGate`, `SettingsMigrationPolicy` tests.

### 2.0.33 highlights (retained)
- Background voice listening in floating-orb foreground service with headless `ChatViewModel` + `SpeechInput` loop (watchdog, backoff, 650ms grace), FGS microphone type with SPECIAL_USE fallback and foreground upgrade.
- Live captions on overlay/HUD via `OrbCaptionBus`; transient 10s idle hiding; touch-through overlay caption.
- VSYNC overlay animation, hardware acceleration, dt clamp; `floatingPetEnabled` defaults ON (one-time migration).
- Slower core rotation in shared `CoreReactionModel`; proactive check-ins + memory every 45 min after first 5 min, quiet hours 22:00–08:00; settings toggles for background voice listening and check-ins.

## Previous Builds
- **2.0.34** (`versionCode 234`), code commit `06631fd`, docs commit `dced9db`, CI run [51824192298](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51824192298) — success. Artifact zip 29,321,009 bytes, SHA-256 `115585b35e88448a72e6f92ca656f787d1249f7fd2514d3260ade77397da27f3`; APK 85,064,887 bytes, SHA-256 `37c96950ad80b88f631af6b1d154834d5d7cd7e6eb072098fe36c3b57a106f14`; copies `/storage/emulated/0/Download/Reetu2.0-2.0.34.apk` and `/storage/emulated/0/Reetu2.0-2.0.34.apk`.
- **2.0.33** (`versionCode 233`), code commit `febd04f`, CI run [51818657862](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51818657862) — success. Artifact id `17861637753`; zip SHA-256 `49c63d24cc497fd76ba257bd67af7d3576a52a3ae05396dd5cc4f9a2483a6009`; APK 85,048,503 bytes, SHA-256 `17f3e4dfff04e8a58289563b4caf7e4a04083fd652a5f0b92b4e42a5dcb10e74`; copies in Downloads and root.
- **2.0.32** (`versionCode 232`), commit `272155e`, CI run [51816380225](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51816380225) — success. Slow particle-core rotation; not delivered separately because 2.0.33 includes it.
- **2.0.31** (`versionCode 231`), commit `a8270f6`, CI run [51813817264](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51813817264) — success. GL first frame only after successful swap; fallback hardening. APK 84,966,555 bytes, SHA-256 `92296673efd5725a30f82609709e099526d9b4522ae828ad14142456e664b3ea`; copies in Downloads and root.
- **2.0.30** (`versionCode 230`), commit `3a2608b`, CI run [51811792023](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51811792023) — success. TextureView EGL ES3 thread + frame health/fallback; old GLSurfaceView removed. APK 84,950,171 bytes, SHA-256 `f2af987a4ab5161b2baf3b2439bc0963239648934feabe08847decee3d0ea544`.
- **2.0.29** (`versionCode 229`), commit `832f8bf`, CI run [51791670059](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51791670059) — success. APK 84,950,171 bytes, SHA-256 `0777d193ecf3822a999e8f6b5f0d96b502481ac602970c847ffcbae7f47d45cf`; installed on phone (base hash matched, manifest `2.0.29`), but visual check found center core still blank/black (fixed in 2.0.30).
- **2.0.28** (`versionCode 228`), CI run [51787891120](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51787891120) — success. APK 84,933,787 bytes, SHA-256 `288d4ba0019f9049528b728139534e99c196970be527a04e983d15742bd0e2f9`. Native GLES 3.0 3D golden-orange particle core, audio reactivity, minimal black HUD; manually installed/verified on phone before 2.0.29.
- **2.0.26** (`versionCode 226`), CI run [51781045598](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51781045598) — success. APK 84,966,496 bytes, SHA-256 `63f77eee0b7cfb9de5de2053093fa87754d3502d12059bfe15498c098da07675`. Removed Android Device TTS; Free Girl Voice default; minimal HUD first pass.
- **2.0.25** (`versionCode 225`), CI run [51778554940](https://github.com/padhiyarparesh777-oss/Reet-Ai-Assistant/actions/runs/51778554940) — success. APK 84,999,292 bytes, SHA-256 `410870a6f610055abae67d1d0e5b5d2d90e9d34b16e6da451fe72f1086f1c183`. Obsidian Gold UI revamp.

## Installation Status (Honest)
- **Delivered to phone, manual install pending:** latest verified build is **2.0.40**, copied to `/storage/emulated/0/Download/Reetu2.0-2.0.40.apk` and `/storage/emulated/0/Reetu2.0-2.0.40.apk` (SHA-256 `356113498cb93c468bd8cb6927f4f3b003dbb1fdc7b50e4609596f206fef0fa2`, 86,898,042 bytes). The installed app base remains **2.0.30** (`versionCode 230`) until the user manually updates; install confirmation of 2.0.31–2.40 has not been received.
- **Manual install steps for 2.0.40:**
  1. Open **Files → Downloads** and tap `Reetu2.0-2.0.40.apk`.
  2. Tap **Install / Update** (same persistent signing keystore; app data stays compatible).
  3. Open Settings → Voice → TTS engine; confirm `Free Pro Female Voice (Hindi + English)` is default and six voices are listed (Swara default, Neerja, Neerja Expressive, Aria, Jenny, Hollie). Keep pitch at neutral `1.00×` and tap Test voice with a Hindi/English line.
  4. Open Settings → AI providers / Chat model picker; confirm default active model is keyless Free AI (`GPT-6 Luna · Free Default` / `free::openai-fast`), and Groq GPT-OSS 20B remains a fallback when needed.
  5. Confirm HUD core, floating Reet icon/sticker overlay, background voice/captions/check-ins, and Fish Audio option still work. Grant overlay + microphone permissions if prompted. On ColorOS/Realme enable battery unrestricted/auto-launch and allow display pop-ups; open Reetu once in foreground so the service can upgrade to microphone FGS type.
- **Unattended install from Termux remains blocked** on this Realme RMX5120 (Android 17, Device Owner `zz.zzz.zzzz`):
  - `pm install -r <path>` → system cannot read FUSE `/storage/...`
  - `pm install -r -S <size>` → `SecurityException: Permission Denial: doCreateSession ... INTERACT_ACROSS_USERS_FULL`
  - `pm install --user 0 -r -S <size>` → `NullPointerException` in `AppOpsService.checkPackage`
  - `/system/bin/am start` → `SecurityException: package=com.android.shell does not belong to uid=10624`
  - `run-as com.reet.reetu2` → permission denied; Termux `logcat`/`screencap`/`SurfaceFlinger` denied, so visual/audio verification needs the user's report/screenshot.

## Remaining On-Device Checks
- Install 2.0.40 and confirm UI/floating icon/overlay/core/captions visually on the phone.
- **Voice quality:** select Free Pro Female Voice → Swara (default), Neerja, Neerja Expressive, Aria, Jenny, Hollie; verify clear professional female Hindi + Hinglish/English pronunciation, neutral 1.0× pitch, speed slider, and honest error when offline. Confirm no Android device TTS is ever used and optional ElevenLabs/Fish Audio still work.
- **Free AI default:** confirm keyless `free::openai-fast` answers chat out of the box; test provider failover to Groq preset and user providers; verify user selection of another model persists and legacy untouched Groq default migrates once to Free AI.
- **Fish Audio TTS:** select Fish Audio (S3 Pro Free); confirm reference/model defaults, preset or own key status, Test voice playback/speed, honest error/fallback (Fish → Free Pro Female Voice → ElevenLabs when keyed), privacy note coverage.
- **2.0.37–2.0.35 features:** floating Reet sticker/icon renders and animates smoothly, drag/tap/long-press/hide works, adjustable animation/appearance settings persist; real-time screen vision, multimodal tool routing, state verification, interactive overlay, 8-state HUD console; continuous voice loop, silent mic, fast BAL app launch and orb-attached overlay work without stuck states.
- Verify HUD core visible, slowly rotating, full 3D organic galaxy with audio reactivity and smooth idle return; GL fallback appears via Canvas within ~2s instead of black if needed.
- Verify weather/clock/notification/wake-word/phone-control flows and background listening/captions/check-ins/Stop action remain truthful and responsive.
- Known limitation to confirm: background voice turns are saved to shared chat DB, but an already-open Activity Chat tab may not live-refresh until conversations refresh/reopen; HUD/overlay captions show the live reply.

## What Is Implemented
- **Voice-first UI (Obsidian Gold + real-time 3D particle core + floating Reet companion):** pure AMOLED `#000000` black + monochrome white/grey chrome with real-time OpenGL ES 3.0 golden-orange nano-particle energy core (4,200 particles, organic asymmetric living-galaxy geometry, glowing interconnections/filaments/holographic shards, full 360° X/Y/Z rotation, audio amplitude/frequency reactivity, adaptive 60 FPS quality, smooth idle return) in `CoreGlRenderer` / `CoreTextureView` / `ReetuOrb`, with matching 3D-projected native Canvas `ReetuOrbOverlayView` for the floating orb and `CompactParticleCore` for small ornaments + GL fallback; floating Reet sticker/icon overlay + adjustable appearance/animation settings; monochrome adaptive launcher and status icons; floating menu near-black with gold Talk row. Minimal Home HUD shows only `Reet Ai` wordmark, Settings gear and large centered core; errors/banners via transient Toasts; `ConfirmSheet` for T2 actions. Includes tap-to-talk floating orb, optional wake word (default OFF), quick-settings tile, chat with structured ActionStep cards/timeline, Chat history, Permissions Center, Settings, Memory, Providers, About.
- **Voice:** Free Pro Female Voice (online female Hindi+English via six Edge neural voices; default professional Swara at neutral 1.0× pitch), optional ElevenLabs female voices, and Fish Audio (S3 Pro Free reference voice, configurable model/reference/key; online-only). Android Device TTS fully removed with honest synthesis-error reporting and fallback; TTS `Visualizer` waveform/FFT feeds the core. Audio attachments support Whisper transcription (separate from TTS). Background voice loop + live captions + proactive check-ins.
- **Free AI + providers:** default keyless Free AI (`free::openai-fast` Pollinations, HF Llama 3.2 3B/Gemma 2 2B failover); Groq preset GPT-OSS 20B → user providers → proxy chain with failover, preset-secret protection, active-model/provider prioritization, Gemini key header, Anthropic turn normalization, streaming cancellation cleanup, key masking/clearing via Android Keystore. Preset Fish Audio key baked only into private artifact via repository secret.
- **Screen vision + agent:** real-time screen reading/vision, multimodal tool routing, action-step state verification, interactive overlay, 8-state HUD console (`AgentActivityScreen`), deterministic Hinglish/Devanagari/English fast-path (`PhoneActionProtocol`), tool-call `AgentLoopRunner`, `ActionGate` policies (T0/T1 auto, T2 confirm, T3 refuse), confirm/reject parsing, request-session guard against double-send, cancellable requests/drafts preservation on voice turns.
- **Memory/Persona:** Warm Reetu default (`ReetuStyle.WARM`) + optional Crisp Jarvis; local memory only; legacy romantic/default facts purged and never re-seeded; secrets blocked from memory/notes; proactive check-ins use saved name or fallback `Tittu`.
- **Phone & settings control:** brightness with real resource range and read-back, volume/ringer/DND, rotation, screen timeout, flashlight, guided Wi-Fi/Bluetooth/data/airplane/hotspot/location quick toggles via Accessibility/Quick Settings + Settings panels, battery/usage settings, notes, reminders (exact/inexact fallback, boot/time-change reschedule, missed-notification honesty), contacts, calls, SMS/WhatsApp compose-only (never silent send), calendar, camera/photo, YouTube/Spotify/app launch, clipboard safe summary, Device Admin lock, torch, etc.
- **Privacy/security:** no root/ADB/Shizuku/privileged bypass, no silent SMS/WhatsApp send, truthful permission/privacy copy (including third-party online TTS providers: Hugging Face Space, ElevenLabs, `api.fish.audio`, plus default Free AI `text.pollinations.ai`), narrow localhost-only cleartext network config, launcher monochrome icon, accessibility config trimmed, unused permissions removed (location/all-files retained because Permissions Center surfaces them).

## Contacts / Docs
- `docs/reetu2/PRODUCT_SPEC.md`, `UI_DESIGN.md`, `CAPABILITY_MATRIX.md`
- `docs/reetu2/UI_REVIEW.md`, `BRAIN_REVIEW.md`, `OBSIDIAN_GOLD_THEME.md`
- Workflow: `.github/workflows/build-reetu2-apk.yml`
- Branch: `origin/reetu2-build`
