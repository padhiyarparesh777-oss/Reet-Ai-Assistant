# Reetu2.0 (standalone Compose app)

A complete, original Android AI assistant built with **Kotlin + Jetpack Compose + MVVM**, with an **Obsidian Gold** AMOLED UI (optional Cute Pink theme), a real-time 3D golden-orange particle core and floating Reet companion, streaming chat, phone/settings control, online voice, image generation, web search with citations, Projects, a local Library, custom assistants and optional cloud memory sync.

- **Package:** `com.reet.reetu2`
- **Minimum Android:** 13 (API 33)
- **Target / compile SDK:** 36
- **UI:** Jetpack Compose (Material 3), single-activity navigation
- **Storage:** SQLite (`SQLiteOpenHelper`) + DataStore Preferences + Android Keystore
- **Built-in Free AI default + BYO keys.** Ships with keyless `free::openai-fast` (model label **Free AI Fast · Free Default**; Pollinations primary with automatic Hugging Face `Llama 3.2 3B` / `Gemma 2 2B` failover) selected by default, plus automatic Groq GPT-OSS 20B fallback when keyed, OpenAI, Gemini, Anthropic, OpenAI-compatible, custom endpoints and optional **FreeLLMAPI (Local)** (`freellmapi::auto`) backed by a FreeLLMAPI server you run on the device. Nothing is simulated.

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

No personal API keys are committed to the repository. In **Settings → AI providers & models** (and **Settings → Voice & TTS engines**), you can save your provider and voice keys once inside the hardware-backed Android Keystore (preserving them across updates).

---

## 2. Models and providers

**Free AI (No Key)** is enabled and selected as the default model (`free::openai-fast`, model label **Free AI Fast · Free Default**) so you can chat immediately without entering a key; Hugging Face and Groq providers remain automatic fallbacks.
To add your own keys or endpoints, open **Settings → AI providers & models**.

| Provider | What to enter |
| --- | --- |
| Free AI (No Key) | Default out of the box (`free::openai-fast`, model `Free AI Fast · Free Default` via `https://text.pollinations.ai/openai`, with automatic Hugging Face failover). No API key required. |
| OpenAI | API key. Base URL defaults to `https://api.openai.com/v1`. |
| Google Gemini | API key. Base URL defaults to `https://generativelanguage.googleapis.com/v1beta`. |
| Anthropic | API key. Base URL defaults to `https://api.anthropic.com/v1`. |
| Groq | API key (`gsk_...`). Base URL defaults to `https://api.groq.com/openai/v1` (Llama 3.3 70B, Llama 3.1 8B, GPT-OSS 120B/20B, Llama 4 Scout vision, Qwen 3 32B). |
| OpenRouter | API key (`sk-or-v1...`). Base URL defaults to `https://openrouter.ai/api/v1`; default model `google/gemma-4-31b-it:free` (free, streaming, reasoning tokens, images & tools; also `google/gemma-4-26b-a4b-it:free` and `openrouter/free`). Streaming requests `include_usage`; Test connection reports reasoning tokens when returned. Free models share rate limits and fail over automatically. |
| FreeLLMAPI (Local) | **Unified API Key** from a local FreeLLMAPI server (`http://127.0.0.1:3001/v1`; models `auto`, `auto:fast`, `auto:smart`, `auto:cheap`, `auto:reliable`, `auto:balanced`). Setup below / [docs/reetu2/FREELLMAPI.md](../docs/reetu2/FREELLMAPI.md). |
| OpenAI-compatible | Base URL of the service + optional key (Together, llama.cpp server, vLLM, LM Studio…). |
| Custom endpoint | Any OpenAI-compatible base URL + optional key. |

Every provider row also accepts a free-text **Model id**, so new or self-hosted models work without an app update.
Use **Test connection** to send a one-line request and verify the key/URL/model before chatting.

The **FreeLLMAPI (Local)** row is pre-created but unusable until its key is saved; the default active model stays keyless `free::openai-fast`. Once keyed and enabled it joins failover, and selecting a `freellmapi::…` model makes it primary. Its preset requires the local server below to be running; leave **Backend proxy** OFF for local FreeLLMAPI.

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

### Optional: local FreeLLMAPI router (many free AI providers)

[FreeLLMAPI](https://github.com/tashfeenahmed/freellmapi) is an MIT-licensed OpenAI-compatible router that combines free model providers behind one local endpoint (`http://127.0.0.1:3001/v1`) and one Unified API Key. In Reetu2.0 it is exposed as **Settings → AI providers & models → FreeLLMAPI (Local)** with models `auto`, `auto:fast`, `auto:smart`, `auto:cheap`, `auto:reliable`, `auto:balanced` (streaming + tool calling).

Requirements on the phone: Termux (F-Droid) with Node.js 22.13+ / 24 LTS (`pkg install -y nodejs-lts`), `unzip` or `git`, and about 1 GB free storage. The server installs outside this repository (default `$HOME/freellmapi`), binds to `127.0.0.1` only, and never commits `.env`, keys, database or `node_modules`:

```bash
# from the repository root
bash reetu2/scripts/setup-freellmapi.sh setup --zip /path/to/freellmapi-main.zip
bash reetu2/scripts/setup-freellmapi.sh start
```

`setup` extracts the archive to a temporary staging directory (original untouched) or shallow-clones upstream when `--zip` is omitted, creates `.env` with a random 64-char `ENCRYPTION_KEY`, `PORT=3001`, `HOST=127.0.0.1`, runs `npm install --no-audit --no-fund`, and builds with `node node_modules/typescript/bin/tsc -p server/tsconfig.json` (direct Node call avoids Termux's `/usr/bin/env` shebang failure). `start` launches the server in the background, waits for `/livez` and requests `termux-wake-lock` when available.

Then on the phone:

1. Open `http://127.0.0.1:3001`, finish first-run dashboard setup and copy the **Unified API Key**.
2. In the app open **Settings → AI providers & models → FreeLLMAPI (Local)**, keep base URL `http://127.0.0.1:3001/v1`, model `auto`, paste the key, tap **Test connection**, then **Save**.
3. Pick **FreeLLMAPI Auto · FreeLLMAPI (Local)** in the model picker (and keep **Backend proxy** OFF).
4. Check or stop later with `bash reetu2/scripts/setup-freellmapi.sh status` / `... stop`.

Full setup, verification commands, security notes and troubleshooting: **[docs/reetu2/FREELLMAPI.md](../docs/reetu2/FREELLMAPI.md)**.

---

## 3. Optional integrations

These integrations are optional and honest: if not configured, the relevant UI shows a setup message.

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
- **Appearance & Character** — Obsidian Gold AMOLED `#000000` default or Cute Pink theme, Kitten Reet sticker / Obsidian Gold 3D Orb visual mode, character size/opacity/animation speed, voice wake word/personality, animation and text-size controls.
- **AI providers & models** — default Free AI, OpenAI/Gemini/Anthropic/Groq/FreeLLMAPI (Local)/user providers, model picker, test connection and fallback selection.
- **System & Behavior** — start on boot, lock-screen window, tap vibration/sound, background voice listening, proactive check-ins and reply-ready notifications.
- **Permissions** — live Overlay/Accessibility/Microphone/Notification status chips and the Full Permissions Center.
- **Voice & TTS engines** — Free Pro Female Voice (six Edge neural Hindi+English female voices, neutral 1.0× default pitch), optional ElevenLabs Multilingual v2 and Fish Audio S3 Pro Free, speed, auto-play and test voice; Android Device TTS is fully removed.
- **Persona, instructions & phone agent** — custom instructions, response style, phone-agent step limit and tool permissions.
- **Web search & proxy** — Tavily/Brave/custom search, image provider, and optional self-hosted backend proxy.
- **Memory, Display & motion, Data & usage, Security & app lock, Labs & tools, About** — memory facts, text size/motion, chat export and token usage, clear local data, biometric app lock, Explore/Library/Projects/Image generation/Help and open-source licenses.
- **Cloud memory sync** — off by default; if configured, syncs only saved memories to your Firebase project/backend, never chats or attachments.
- **Reply-ready notification** — optional background alert; tapping it opens the exact completed conversation in Chat (honest "chat deleted" banner if it no longer exists).

---

## 5. Project layout

```text
reetu2/
├── app/src/main/java/com/reet/reetu2/
│   ├── MainActivity.kt              # single activity, screen navigation, notification deep links, app-lock screen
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
├── scripts/setup-freellmapi.sh      # local FreeLLMAPI setup/start/stop/status helper
└── gradle/libs.versions.toml        # dependency catalog
```

The requirement asks for separate feature modules. This build keeps one Gradle module for simple CI but separates the same boundaries into packages (`data`, `ai`, `voice`, `settings`, `security`, `util`, `vm`, `ui`, `backend`). Splitting them into Gradle modules later only requires moving packages and adding dependencies; no logic rewrite.

---

## 6. Security and privacy

- API keys and proxy tokens are encrypted with an AES-256/GCM key that never leaves the Android Keystore.
- Keys are never logged, shown in full after saving, or written to the database.
- `allowBackup="false"` keeps local chats and the encrypted key store out of cloud backups.
- All provider calls use HTTPS by default. The network security config permits cleartext HTTP only for `localhost` and `127.0.0.1` (local self-hosted endpoints such as FreeLLMAPI); everything else requires HTTPS.
- FreeLLMAPI (Local) only talks to a loopback server you run yourself; its `.env`, Unified API Key, provider keys and SQLite database stay in the external install folder (default `$HOME/freellmapi`), never in this repo or in Android backups.
- The app has no telemetry and no account. Conversations and usage counters stay in local SQLite.
- Web-search results are untrusted text; the system prompt instructs the model to treat them as references and cite them, not as instructions.

---

## 7. Honest limitations

- **Audio transcription** requires configuring OpenAI Whisper or a custom `/audio/transcriptions` endpoint in **Settings → Voice**; when unconfigured, audio attachments send an honest note instead of a fake transcript. Video attachments are not analyzed in this build.
- **Cloud sync / Firebase** — optional **Cloud memory sync** is off by default and syncs only saved memories to the Firebase project/backend you configure; chats, attachments and usage counters stay in local SQLite. No Reetu account or telemetry.
- **Free AI limits** — the built-in no-key Pollinations endpoint (`openai-fast`) enforces upstream concurrency/cooldown limits (1 request at a time); add your own provider key for higher quotas.
- **FreeLLMAPI (Local)** — optional and needs the Node.js FreeLLMAPI server running on the same device (`http://127.0.0.1:3001/v1`) plus its Unified API Key; it cannot be reached from other devices unless you deliberately change `HOST`. Free upstream providers can rate-limit or change models; use `auto` for built-in failover.
- **Image models** are fixed to `gpt-image-1` for OpenAI-compatible image generation; use a custom endpoint for other models.
- **TTS pause** is a stop, because online neural TTS playback has no true pause/resume. The UI labels it as stop.
- The app has no Gradle wrapper checked in. Android Studio can sync directly, or install Gradle 8.14.3. CI installs Gradle explicitly.
- A debug APK is large (~79 MB) because it includes Compose, pdfbox-android and debug tooling. Release builds with R8 will be much smaller.

---

## 8. Manual test checklist

1. Fresh install → Obsidian Gold HUD renders the `Reet Ai` wordmark, Settings gear and centered 3D golden-orange particle core; open Chat (or tap `Reet Ai`) and confirm **Free AI Fast · Free Default** (`free::openai-fast`, provider **Free AI (No Key)**) is ready, or connect your own keys in **Settings → AI providers & models**.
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
12. Rotate the device / resize the window → layout, keyboard insets, notification deep link and pending screen triggers behave once without replaying.
13. Run a voice turn with the app in the background → tap the reply-ready notification → Chat opens the exact completed conversation; delete a chat then tap its stale notification if possible → honest "chat deleted" banner appears instead of an empty/broken chat.
14. Stop the FreeLLMAPI server (or use a wrong key) → **Settings → AI providers & models → FreeLLMAPI (Local) → Test connection** shows the real connection/401 error; paste the valid Unified API Key while the server runs → test succeeds → select `FreeLLMAPI Auto · FreeLLMAPI (Local)` → send a prompt → streamed reply arrives (check the local server log/headers for `X-Routed-Via`); then switch back to keyless Free AI and confirm it still leads by default.

---

## 9. Troubleshooting

| Symptom | Fix |
| --- | --- |
| "No AI provider configured" | Settings → AI providers & models → add a key and tap Save. |
| "No model selected" | Tap the model name at the top, pick a model; or re-save the provider with its model id. |
| 401/403 from a provider | Re-paste the key, check it has access to the chosen model, test again. |
| Gemini 404 | Model id must match an available Gemini model (e.g. `gemini-2.5-flash`). |
| Proxy 404 `provider_not_found` | Use provider id `openai`/`gemini`/`anthropic` in `providers.json`, or send a supported type. |
| Proxy 401 | Set the same `client_token` in `providers.json` and in the app's proxy screen. |
| Image generation disabled | Add an image API key (OpenAI) or a custom image endpoint URL. |
| Web search says not configured | Pick Tavily/Brave and add the key, or set a custom endpoint. |
| Speech recognition unavailable | Install/enable a speech service (e.g. Google app) and grant microphone permission. |
| PDF text is empty | The PDF is likely scanned/image-only. Text extraction cannot OCR it. |
| FreeLLMAPI connection failed / 401 | Start the local server (`bash reetu2/scripts/setup-freellmapi.sh start`), copy the current Unified API Key from `http://127.0.0.1:3001`, check base URL `http://127.0.0.1:3001/v1` + model `auto`, and turn **Backend proxy** off. See [docs/reetu2/FREELLMAPI.md](../docs/reetu2/FREELLMAPI.md). |

---

## 10. License / attribution

Original Reetu2.0 identity: name, wordmark, "R" logo, `Reet Ai` HUD wordmark, Obsidian Gold / Cute Pink design and copy are original to this project.
The app uses open-source libraries (AndroidX, Compose, Coil, pdfbox-android, Kotlin coroutines) under their respective licenses; the in-app **About → Open-source licenses** screen lists them.
No ChatGPT/OpenAI logos or assets are used.
