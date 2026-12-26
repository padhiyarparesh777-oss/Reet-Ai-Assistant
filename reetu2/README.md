# Reetu2.0 (standalone Compose app)

A complete, original Android AI assistant built with **Kotlin + Jetpack Compose + MVVM**, with a blue design system, light/dark themes, streaming chat, attachments, voice, image generation, web search with citations, a local Library, custom assistants and an optional self-hosted AI proxy.

- **Package:** `com.reet.reetu2`
- **Minimum Android:** 13 (API 33)
- **Target / compile SDK:** 36
- **UI:** Jetpack Compose (Material 3), single-activity navigation
- **Storage:** SQLite (`SQLiteOpenHelper`) + DataStore Preferences + Android Keystore
- **Built-in Free AI default + BYO keys.** Ships with keyless `free::openai-fast` (Pollinations, with automatic Hugging Face `Llama 3.2 3B` / `Gemma 2 2B` failover) selected by default, plus OpenAI, Gemini, Anthropic, Groq, OpenAI-compatible and custom endpoints as fallbacks or explicit choices. Nothing is simulated.

> This folder is independent of the older `android-app/` project at the repository root
> (`com.reet.assistant`). It has its own Gradle build and package id, so both can be installed side by side.

---

## 1. Build and install

### Android Studio (recommended)

1. Open the `reetu2/` folder as a project (not the repository root).
2. Use **JDK 17** (`Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK`).
3. Let Gradle sync. The project pins AGP 8.13.2, Kotlin 2.3.0 and Compose BOM 2025.12.00.
4. Run the `app` configuration on a device/emulator with Android 13+.

### Command line

Install Gradle 8.14.3 (or newer 8.x) and an Android SDK with platform 36 and build-tools 36.0.0:

```bash
cd reetu2
export ANDROID_HOME=/path/to/android-sdk
gradle assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

### GitHub Actions & Consistent APK Signing

`.github/workflows/build-reetu2-apk.yml` builds the APK on pushes to `reetu2-build` and on manual runs,
then uploads it as the `Reetu2-APK` artifact and updates the `reetu2-apk` release.

When `REET_KEYSTORE_BASE64`, `REET_KEYSTORE_PASS`, `REET_KEY_ALIAS`, and `REET_KEY_PASS` are configured in
GitHub Repository Secrets, CI signs every build with the same persistent signing keystore and increments
`versionCode` automatically so APK updates install cleanly over previous builds without uninstalling.

No personal API keys are committed to the repository. In **Settings → Special Features → API & Engine**, you can save
your Groq and ElevenLabs keys once inside the hardware-backed Android Keystore (preserving them across updates).

---

## 2. Models and providers

**Free AI (No Key)** is enabled and selected as the default model (`free::openai-fast`) so you can chat immediately without entering a key; Groq preset/user providers remain automatic fallbacks.
To add your own keys or endpoints, open **Sidebar → Settings → AI providers**.

| Provider | What to enter |
| --- | --- |
| Free AI (No Key) | Default out of the box (`free::openai-fast` via `https://text.pollinations.ai/openai`). No API key required. |
| OpenAI | API key. Base URL defaults to `https://api.openai.com/v1`. |
| Google Gemini | API key. Base URL defaults to `https://generativelanguage.googleapis.com/v1beta`. |
| Anthropic | API key. Base URL defaults to `https://api.anthropic.com/v1`. |
| Groq | API key (`gsk_...`). Base URL defaults to `https://api.groq.com/openai/v1` (Llama 3.3 70B, Llama 3.1 8B, GPT-OSS 120B/20B, Llama 4 Scout vision, Qwen 3 32B). |
| OpenAI-compatible | Base URL of the service + optional key (OpenRouter, Together, llama.cpp server, vLLM, LM Studio…). |
| Custom endpoint | Any OpenAI-compatible base URL + optional key. |

Every provider row also accepts a free-text **Model id**, so new or self-hosted models work without an app update.
Use **Test connection** to send a one-line request and verify the key/URL/model before chatting.

**Fallback model:** choose a second model in the same settings page. It is used only if the first provider fails before emitting any text.

**No active provider:** if you disable Free AI without configuring another provider, sending returns a clear setup message.
The app never fabricates a reply.

### Optional: server-side proxy (keys off the phone)

`backend/reet_proxy.py` is a dependency-free, OpenAI-compatible proxy that keeps provider keys on a server.

```bash
cd reetu2/backend
cp providers.example.json providers.json     # edit keys / env var names
export OPENAI_API_KEY=sk-...
export GEMINI_API_KEY=...
export ANTHROPIC_API_KEY=...
python3 reet_proxy.py --host 0.0.0.0 --port 8787 --config providers.json
```

Then in the app: **Settings → AI providers → Backend proxy**, enter the public HTTPS URL
(for example `https://ai.example.com`; the app calls `<url>/v1/chat/completions`) and the same
`client_token` you set in `providers.json`.

- The app sends `X-Reet-Provider`, `X-Reet-Provider-Id` and, when configured, `X-Reet-Client-Token`.
- Default provider ids are `openai`, `gemini`, `anthropic` and `groq`; keep those ids in `providers.json` or use the type fallback.
- The proxy supports OpenAI passthrough, Gemini SSE translation and Anthropic SSE translation, non-stream requests, per-IP rate limiting and `/health`.
- Terminate TLS at Caddy/nginx/Cloudflare in production and **always set a client token**.
- Run the proxy tests:

```bash
cd reetu2/backend
python3 -m unittest -v test_reet_proxy
```

---

## 3. Optional integrations

All three are optional and honest: if they are not configured, the relevant UI shows a setup message.

### Web search with citations

**Settings → Web & image → Web search provider**

- **Tavily** — API key, 5 results per query.
- **Brave Search** — API key, 5 results per query.
- **Custom** — HTTPS endpoint that accepts `{ "query": "...", "max_results": 5 }` and returns `{ "results": [ ... ] }` or `{ "items": [ ... ] }`, with `title`/`name`, `url`/`link`, and `content`/`snippet`/`description`.
- Turn the globe toggle on in the composer. Fetched sources are added to the system prompt and a clickable **Sources** list is appended to the reply.

### Image generation

**Settings → Web & image → Image provider**

- **OpenAI Images** — add an image API key. Uses `gpt-image-1`; style suffix, aspect ratio and quality are mapped to API values.
- **Custom endpoint** — your own text-to-image endpoint. The app POSTs `{ prompt, n, size }` and accepts `{ data: [{ b64_json }] }` or `{ data: [{ url }] }`.

Generated images can be previewed, regenerated, downloaded to `Pictures/Reetu2.0`, shared, or saved to the Library.
Without a configured provider the Create image screen is read-only and says so.

---

## 4. What is in the app

### Chat
- Streaming replies with typing indicator, stop button, auto-scroll that respects manual scrolling.
- Markdown: headings, lists, tables, blockquotes, rules, fenced code blocks with copy, inline code, links, and a compact math card.
- Per-message copy, edit (user messages), delete, regenerate, like/dislike, read aloud, share and PDF export.
- Long-press a conversation in the sidebar to rename, pin, archive/unarchive or delete it.
- Sidebar groups chats into Today / Yesterday / Previous 7 days / Previous 30 days / Older and has its own archive section.
- Search chats by title or message content.
- Conversation export: native share sheet, TXT or PDF.

### Attachments & model capabilities
- Bottom sheet: upload photos, take photo, upload files, analyze document, upload PDF, upload audio.
- Images are resized and sent to vision-capable models; photo options in the composer are automatically gated when the active model does not support vision (`vision` / `docs` badges are shown in the model picker).
- PDF text is extracted with pdfbox-android; DOCX/XLSX/CSV/plain-text/code files are read locally; every attachment is copied into app storage before sending.
- Multiple attachments per message with previews and removal.
- **Audio:** when an audio transcription provider is configured in **Settings → Voice** (OpenAI Whisper or a custom `/v1/audio/transcriptions` endpoint), uploaded audio is transcribed automatically; otherwise an honest unconfigured note is sent instead of a fake transcript.

### Home HUD & 3D energy core
- Pure black minimal Home HUD: top-left **Reet Ai** wordmark (white with golden `Ai`; tap opens Chat), top-right Settings gear, and one large centered **real-time 3D golden-orange nano-particle energy core** (tap to talk / stop / cancel). No extra buttons, cards, state labels, transcripts, or persistent banners; errors and banners show as transient Android Toasts and the pending-action `ConfirmSheet` stays.
- Native **OpenGL ES 3.0** renderer (`ui/hud/CoreGlRenderer.kt`, `CoreShaders.kt`, `ParticleCoreGeometry.kt`): 4,200 deterministic particles in an organic asymmetric living-galaxy shape (lobes, uneven 3D tendrils, core knot, wisps, hero shards) with glowing neighbour links, flowing energy filaments and holographic shards; no fixed circle, sphere, ring or perfect orbit. Full 360° X/Y/Z rotation with perspective, additive HDR-style FBO scene, bright-pass + Gaussian bloom and filmic composite on pure black.
- **Audio-reactive:** live microphone RMS while listening (`SpeechInput` → `OrbAudioBus`) and real waveform/FFT data from the TTS `MediaPlayer` `Visualizer` while speaking drive expansion/contraction, vibration, pulse, glow and rotation speed; envelopes decay smoothly back to idle with no jump, freeze or reset.
- **Adaptive 60 FPS:** `CoreQualityGovernor` steps particle fraction, render scale and bloom iterations down/up based on frame pacing (even LOW draws >2,000 particles); point sprites clamp to the device's `GL_ALIASED_POINT_SIZE_RANGE`; Reduce motion / Battery Saver in IDLE render a deterministic still frame.
- The floating overlay orb (`ReetuOrbOverlayView`) and compact 72dp instances (`CompactParticleCore`, e.g. About) render 3D-projected subsets of the same shared geometry and reaction model on native Compose/Android Canvas.

### Voice
- Inline **Mic button right beside Send** inside chat for instant talk-back in Hindi, Hinglish, or English (plus full-screen **Voice mode** with animated waveform).
- Three online female read-aloud voice engines configurable in **Settings → Voice** (Android's built-in TextToSpeech engine is not used):
  - **Free Pro Female Voice (default, Hindi + English, no key required)**: six free Edge neural female voices — default `hi-IN-SwaraNeural` (professional Hindi/Hinglish female), `en-IN-NeerjaNeural` (professional Indian English), `en-IN-NeerjaExpressiveNeural` (warm Indian English), `en-US-AriaNeural`, `en-US-JennyNeural`, and `en-GB-HollieNeural`. Default pitch is neutral 1.0× (legacy untouched 1.15× cute pitch migrates to 1.0× once). If the free service is busy, Reetu retries with ElevenLabs when a key is available; otherwise it shows an honest error.
  - **ElevenLabs (Multilingual v2)**: professional Hindi+English female presets (`Nehal`, `Janvi`, `Jessica`, `Sarah`) or any custom Voice ID using your encrypted free-tier or paid ElevenLabs `xi-api-key`. No offline device TTS fallback.
  - **Fish Audio (S3 Pro Free)**: online reference-voice engine (`933563129e564b19a115bedd57b7406a`, `s3-pro-free`) with preset or user key; fails over to Free Pro Female Voice → ElevenLabs when a key is present.
- Per-message read aloud, stop playback, and optional auto-play of replies.
- Language chips: English (IN/US), Hindi, Marathi, Tamil, Bengali, Spanish, French (device support varies).
- Optional Whisper / custom `/audio/transcriptions` integration for audio file attachments.

### Projects
- Dedicated **Projects** workspace in the sidebar to group related conversations with standing project instructions and shared reference files (PDF/DOCX/XLSX/CSV/text).
- Start new chats directly inside a project or assign/move existing chats via the chat **More** menu.

### Library
- Uploaded files, generated images, documents and conversations in one list.
- Search, type filters, date/name sorting.
- Open, preview images, rename, delete, share, download to `Downloads/Reetu2.0`, or jump back into a chat.

### Explore assistants
- Eight categories: Writing, Education, Coding, Productivity, Business, Creativity, Research, Image Creation.
- Built-in assistants plus user-created assistants (name, description, instructions, category, knowledge notes or an attached knowledge file).
- Starting an assistant creates a conversation with its instructions in the system prompt.

### Settings
- **Special Features** — Phone Control & Direct Auto-Execute (open/close apps, YouTube direct autoplay, screen touch/scroll/UI reading via `ReetAccessibilityService`, keyboard/Gboard text injection & send, flashlight/volume/brightness/settings panels), Permissions Hub (Accessibility, Device Admin screen lock via `ReetDeviceAdminReceiver`, overlay, write settings, notification listener, battery exemption, runtime permissions), API & Engine quick hub, and Reet Companion Persona + Permanent Cloud Memory (SQLite + Firebase Realtime DB / Firestore REST + Backend `/v1/memories` sync).
- **Personalization** — display name, avatar, custom instructions, response style, reply language.
- **Appearance** — pitch-black AMOLED dark theme (`#000000`) by default (with system/light options), six accent colours, font scale, screen & message animations.
- **Floating Pet & Special Features** — draggable animated Reet · Reetu · Reetly overlay companion (`ReetFloatingPetService`), background/battery unrestricted controls, DND/calls/all device permissions hub, and silent Reet companion memory.
- **Voice** — Free Pro Female Voice via six Edge neural Hindi+English female voices (`hi-IN-SwaraNeural` professional default, `en-IN-NeerjaNeural`, `en-IN-NeerjaExpressiveNeural`, `en-US-AriaNeural`, `en-US-JennyNeural`, `en-GB-HollieNeural`), neutral 1.0× default pitch, optional ElevenLabs Multilingual v2 and Fish Audio, inline chat mic button, speed, auto-play, and Voice Mode. Android Device TTS is fully removed.
- **Data controls** — local usage counters, export all chats, clear local chat/library/usage data.
- **Security** — biometric app lock, privacy notes.
- **Notifications** — optional reply-ready notification when the app is in the background (runtime permission handled).
- **About** — version, licenses and open-source notices.

---

## 5. Project layout

```text
reetu2/
├── app/src/main/java/com/reet/ai/
│   ├── MainActivity.kt              # single activity, screen navigation, app-lock screen
│   ├── ReetApp.kt                   # application service locator
│   ├── core/Models.kt               # domain models, settings, enums
│   ├── data/                        # SQLite database + repositories
│   ├── settings/                    # DataStore settings
│   ├── security/SecretsStore.kt     # Keystore AES-GCM secret storage
│   ├── ai/                          # providers, streaming, search, images, transcription, ChatEngine
│   ├── voice/                       # SpeechRecognizer + Free Pro Female Voice/ElevenLabs/Fish neural TTS wrappers
│   ├── util/                        # file ingest, sharing/PDF/TXT, media saving, notifications
│   ├── vm/                          # Chat, Projects, Settings, Library, Explore, Image view models
│   └── ui/                          # theme, chat, sidebar, projects, settings, library, explore,
│                                    # image, voice, markdown and shared components
├── app/src/main/res/                # strings, themes, adaptive icon, FileProvider paths
├── app/src/test/                    # JVM unit tests (model catalog, titles, ingest, factory, time)
├── backend/                         # optional stdlib Python proxy + tests
└── gradle/libs.versions.toml        # dependency catalog
```

The requirement asks for separate feature modules. This build keeps one Gradle module for simple CI but separates the same boundaries into packages (`data`, `ai`, `voice`, `settings`, `security`, `util`, `vm`, `ui`, `backend`). Splitting them into Gradle modules later only requires moving packages and adding dependencies; no logic rewrite.

---

## 6. Security and privacy

- API keys and proxy tokens are encrypted with an AES-256/GCM key that never leaves the Android Keystore.
- Keys are never logged, shown in full after saving, or written to the database.
- `allowBackup="false"` keeps local chats and the encrypted key store out of cloud backups.
- All provider calls use HTTPS by default. `usesCleartextTraffic` is enabled only so a self-hosted proxy on a LAN can be used during development; use HTTPS for anything beyond local testing.
- The app has no telemetry and no account. Conversations and usage counters stay in local SQLite.
- Web-search results are untrusted text; the system prompt instructs the model to treat them as references and cite them, not as instructions.

---

## 7. Honest limitations

- **Audio transcription** requires configuring OpenAI Whisper or a custom `/audio/transcriptions` endpoint in **Settings → Voice**; when unconfigured, audio attachments send an honest note instead of a fake transcript. Video attachments are not analyzed in this build.
- **Cloud sync / Firebase Auth** is not wired. Everything is local (SQLite v2); the older project's Firebase setup is not used by this app.
- **Free AI limits** — the built-in no-key Pollinations endpoint (`openai-fast`) enforces upstream concurrency/cooldown limits (1 request at a time); add your own provider key for higher quotas.
- **Image models** are fixed to `gpt-image-1` for OpenAI-compatible image generation; use a custom endpoint for other models.
- **TTS pause** is a stop, because online neural TTS playback has no true pause/resume. The UI labels it as stop.
- The app has no Gradle wrapper checked in. Android Studio can sync directly, or install Gradle 8.14.3. CI installs Gradle explicitly.
- A debug APK is large (~79 MB) because it includes Compose, pdfbox-android and debug tooling. Release builds with R8 will be much smaller.

---

## 8. Manual test checklist

1. Fresh install → home shows "What can I help you with?" with **Free AI (No Key)** ready (`openai-fast`), or connect your own keys in **Settings → AI providers**.
2. Add an OpenAI/Gemini/Anthropic key → **Test connection** succeeds → model appears in the top-bar picker.
3. Send a prompt → words stream in → stop mid-stream → partial text remains and is saved.
4. Kill and reopen the app → the conversation and its messages are still there.
5. Attach a PDF and an image → previews appear → send → text/tables and image are referenced in the reply.
6. Long-press a chat → rename, pin, archive; open Archived → unarchive.
7. Create an image → download to Pictures → Save to Library → open Library → share.
8. Enable web search with a Tavily/Brave key → ask a current-events question → Sources links appear.
9. Voice mode → grant microphone → speak → transcript → Send → read reply aloud.
10. Settings → toggle app lock → background the app → biometric prompt locks it.
11. Settings → Data controls → export all chats → TXT share sheet; clear data → chat resets cleanly.
12. Rotate the device / resize the window → layout and keyboard insets stay usable.

---

## 9. Troubleshooting

| Symptom | Fix |
| --- | --- |
| "No AI provider configured" | Settings → AI providers → add a key and tap Save. |
| "No model selected" | Tap the model name at the top, pick a model; or re-save the provider with its model id. |
| 401/403 from a provider | Re-paste the key, check it has access to the chosen model, test again. |
| Gemini 404 | Model id must match an available Gemini model (e.g. `gemini-2.5-flash`). |
| Proxy 404 `provider_not_found` | Use provider id `openai`/`gemini`/`anthropic` in `providers.json`, or send a supported type. |
| Proxy 401 | Set the same `client_token` in `providers.json` and in the app's proxy screen. |
| Image generation disabled | Add an image API key (OpenAI) or a custom image endpoint URL. |
| Web search says not configured | Pick Tavily/Brave and add the key, or set a custom endpoint. |
| Speech recognition unavailable | Install/enable a speech service (e.g. Google app) and grant microphone permission. |
| PDF text is empty | The PDF is likely scanned/image-only. Text extraction cannot OCR it. |

---

## 10. License / attribution

Original Reetu2.0 identity: name, wordmark, "R" logo, blue design system and copy are original to this project.
The app uses open-source libraries (AndroidX, Compose, Coil, pdfbox-android, Kotlin coroutines) under their respective licenses; the in-app **About → Open-source licenses** screen lists them.
No ChatGPT/OpenAI logos or assets are used.
