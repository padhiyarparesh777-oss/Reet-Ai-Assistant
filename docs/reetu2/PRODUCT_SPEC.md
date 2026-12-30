# Reetu2.0 — Product Specification

> **2026-12-30 implementation update (v2.0.102):** **Minimal professional icon, restored green JARVIS theme, grid Settings with smooth transitions.** New adaptive launcher icon, Android 13+ monochrome themed icon, status notification icon and matching Compose `ReetuMark` use a minimal geometric Gemini-style design: one precision ring around a sculpted 4-point AI spark with a subtle companion micro-spark on pure black, no cartoon elements. JARVIS AI colors are restored from sky blue to cyber cyan/emerald green (`#00F0FF` primary, `#00FF88` secondary) across `Tokens.kt`, OpenGL shaders, GL/Canvas floating orbit, overlay policy, HUD, dashboard, agent activity badges and persona profile; REET AI retains neon pink/magenta. Settings root is now a 2-column grid of icon tiles grouped as Account & Agents, Intelligence/Voice & Monitor, System/Privacy & Tools and Quick Controls, with long-press Hidden Advanced preserved; `SettingsGridCard` and `SettingsQuickToggleCard` add spring press feedback, animated icon/border/toggle colors, and Settings sub-pages plus top-level screens use eased fade/slide/scale transitions (disabled when animations are off). All existing routes, toggles, deep-link Back behavior, Guardian dashboard, dashboard/navigation, telemetry, voice/Gemini failover, Gmail, privacy rules and no-root/ADB/Shizuku constraints are unchanged. Build green on CI run #102 (`2.0.102` / `versionCode 302`, run 52755780600); on-device visual verification pending. Exposed Gemini key must be rotated (`REET_PRESET_GEMINI_KEY` baked into APK); free-tier quota may return 429/503.

> **2026-12-29 implementation update (v2.0.101):** **Reet System Guardian autonomous monitor + AI Bug Hunter.** New `monitor/` package provides structured app-level diagnostics (`GuardianEvent`) captured through observability hooks across MainActivity/navigation, uncaught crash/ANR watchdog, runtime memory/CPU/battery metrics, AI providers/model routing/failover, REET/JARVIS Gemini Live voice engine, STT/TTS, mic permission/audio, background service/overlay, automation tools, notifications, database/storage and settings. SQLite DB bumped to **v7** with protected `guardian_events` / `guardian_bugs` tables in `reet_ai.db` (excluded from Clear All Data); events/notebook persist locally and are searchable/filterable by date/time, severity, component, provider, agent, unresolved and text. Settings → Hidden Advanced → Developer Tools → **Reet System Guardian** dashboard shows real ACTIVE/PAUSED state + pause switch, monitor AI model, app uptime/version, device RAM, app memory, CPU where available, network, active agent, voice engine, error/critical/warning/fixed/unresolved totals, live severity-colored event log, configurable monitor/analysis intervals/retention/max events, expandable event and bug notebook cards, and one-tap Copy All Logs / Copy Errors Only / Copy AI Analysis / Copy Unresolved Bugs / Export TXT / Export JSON / Clear Logs. Reports begin with `REET AI SYSTEM DIAGNOSTIC REPORT` with Error ID, Timestamp, Component, Severity, Exception, Error Message, Stack Trace, Recent Events, Root Cause Analysis, Suggested Fix, Confidence and Status. The AI Bug Hunter batches suspicious/error events asynchronously to existing free LLM providers via `ProviderChain` (proxy forced off, provider cooldowns, recursion guard, timeout, bounded retry/backoff, persisted `PENDING/DONE/FAILED` offline queue); inputs are sanitized (API keys/tokens/passwords/OTP/PIN/emails redacted, truncated), JSON parsing is validated, unknown source locations return `Not identifiable from provided diagnostics` (never invented), and analyses stay `UNRESOLVED` until the user marks/verifies a fix. Monitoring is read-only: no conversation/mic audio recording, no secret storage, no shell/file modification, no automatic repair. Build green on CI run #101 (`2.0.101` / `versionCode 301`, `GuardianTests` passed); on-device dashboard/AI analysis verification pending, exposed Gemini key must be rotated.

> **2026-12-29 implementation update (v2.0.87):** **Sky Blue JARVIS, high-graphics HDR GL orbit, silent mic, multi-key Gemini pool, per-agent token usage, expanded live device profile, auto-agent, 1-tap OAuth/Firebase.** JARVIS AI palette is sky blue (primary `#38BDF8`, secondary `#7DD3FC`) across shaders/overlay/GL orbit/ReetuMark/icons/voice HUD/dashboard, with REET AI retaining neon pink/magenta and no layout change. Floating orbit uses OpenGL ES 3.0 HDR bloom (`CoreTextureView` + `JarvisCoreGlRenderer`) with 3D-projected Canvas fallback, state-reactive 360° particles/filaments/irregular orbits/volumetric core and adaptive quality. Mic on/off beep removed completely; earcons/chimes suppressed around transitions and wake-grace preserved; background listening stays always-on with no audible indicator. `GeminiKeyPool` manages multiple Gemini keys/accounts encrypted in `KEY_GEMINI` (SHA-256 fingerprints, per-key daily budget default 1,000,000, 15-min quota cooldown, healthy-first ordering); `ProviderChain` expands per-key candidates, TTS rotates keys and Live quota-failed keys are marked exhausted with bounded Live auto-retry on the next healthy key; remaining display reflects configured daily budget/cooldown only (real quota is not exposed except quota errors). DB v6 adds `usage_events.agent_id` + `(day, agent_id)` index; dashboard shows REET/JARVIS tokens used under the agent bar alongside pool quota/KEY tag and Settings shows per-agent token rows; AUTO ON/OFF chip controls `AutoAgentRouter`. Live device context adds locale/timezone, display, IME, accessibility/overlay/listener state and installed launchable apps (≤80) to prompt/Live so the agent can open apps, read the screen and tap/type; `type_text` draft asks confirmation before `press_send`. Settings → Account imports `google-services.json` (project ID/API key/database URL/Web Client ID) for Firebase + Google profile OAuth; Gmail App Password/OAuth paths unchanged. Build green on CI run #87 (`2.0.87` / `versionCode 287`); on-device checks pending, exposed Gemini key must be rotated.

> **2026-12-29 implementation update (v2.0.78):** **Static-audit hardening + headset-safe bottom speaker routing + Hinglish STT.** One-shot Gemini TTS uses `USAGE_MEDIA` + `CONTENT_TYPE_SPEECH`; Gemini Live duplex uses `USAGE_VOICE_COMMUNICATION` + explicit `setCommunicationDevice(built-in speaker)` on Android 12+ (cleared on teardown) so hardware AEC stays valid while audio plays from the bottom main loudspeaker. Both routing paths respect connected wired/Bluetooth headsets, set max track volume, apply `LoudnessEnhancer` (1000 mB speaker / 300 mB headset) and soft-knee PCM boost (2.0× speaker / 1.25× headset, ~+6 dB), and release audio resources idempotently; this supersedes the 2.0.76 detail that routed Live duplex via `USAGE_MEDIA`. Live/TTS lifecycle hardened: atomic session sequencing + lock, old mic job cancel/join, non-blocking playback writes, tool-call cancellation + blank-ID omission, preview Live model without `NON_BLOCKING` tools, nested `interactionStatus` parsing, token-guarded TTS callbacks and dedicated release executor; `GeminiTtsClient` rejects blank/malformed JSON, invalid base64, empty 2xx bodies and truncated/interrupted responses. HUD key check is pending-aware and lifecycle/exit paths reset continuous mode and publish `STOPPED`; Live tool calls now pass validation → agent tool gate → pre-flight → `ActionGate` → `autoExecuteActions` check (never fakes execution). Settings deep-linked Back exits cleanly, selection rows use canonical codes and ellipsize values, sliders commit on release, long-press card has accessibility labels, and Gemini Live duplex toggle is only active under the Gemini Live engine (VoxCPM2 shows it disabled). All Settings path hints refreshed to real sections; stale duplicate `JarvisHud` branch removed. Speech supports `en-IN`/`hi-IN`/`gu-IN`/`mr-IN`/`ta-IN`/`bn-IN`/`en-US`/`en-GB`, Hinglish detection, API 34+ SpeechRecognizer language switch, and natural Hindi/Hinglish Gemini 3.8 TTS style metadata. Build green on CI run #78 (`2.0.78` / `versionCode 278`); on-device audio/routing/Hindi/mic/Settings checks remain pending. The exposed Gemini test key must be rotated (`REET_PRESET_GEMINI_KEY` is baked into this APK); free-tier quotas may return 429/503.

> **2026-12-29 implementation update (v2.0.76):** **Bottom main speaker routing + louder voice + Hindi/Hinglish for both agents.** `VoiceSpeakerOutput.kt` routes Gemini Live and Gemini TTS through `USAGE_MEDIA`/`CONTENT_TYPE_SPEECH`, explicitly prefers the built-in bottom loudspeaker, sets full track volume, and adds a 10 dB `LoudnessEnhancer` (safely released with the track). This replaces `USAGE_VOICE_COMMUNICATION` (earpiece/top speaker) and `USAGE_ASSISTANT`. REET AI and JARVIS AI Live system instructions now both explicitly understand and answer in Hindi, Hinglish (Roman Hindi + English), or English matching the user's message, with preferred-language setting support. Build green on CI run #76 (`2.0.76` / `versionCode 276`).

> **2026-12-29 implementation update (v2.0.75):** **Verified Gemini text + Gemini Live/TTS voice, strict REET/JARVIS gender voices, section-wise Settings.** Default voice engine is **Gemini Live** (`gemini-4-live`, fallback verified `gemini-3.8-live`, `gemini-3.8-live-extended-thinking` with `thinkingLevel=LOW`, `gemini-3.1-flash-live-preview`, `gemini-2.5-flash-native-audio-latest`) with **Gemini 3.8 Flash TTS** via `/v1beta/interactions` (`gemini-3.8-flash-tts` default; `gemini-3.8-flash-lite-tts`, `gemini-3.1-flash-tts-preview`). **REET AI uses strictly female voices** (`Aoede` default, `Achernar`, `Despina`) and **JARVIS AI strictly male voices** (`Charon` default, `Alnilam`, `Algenib`); mismatched/unknown choices auto-revert, enforced across Live, TTS, Settings and agent profiles. Gemini text catalog contains only tested-working models: `gemini-3.5-flash-lite` (default), `gemini-3.1-flash-lite`, `gemini-3.1-flash-lite-preview`, `gemini-flash-lite-latest`, `gemini-3-flash-preview`, `gemini-3.5-flash`, `gemini-3.6-flash`, `gemma-4-26b-a4b-it` (vision/chat, no tool calling); retired `gemini-2.5-flash`, `gemini-2.5-pro`, `gemini-2.5-flash-lite`, `gemini-2.0-flash`, `gemini-4-argon` auto-migrate to `gemini-3.5-flash-lite`; `GeminiProvider` strips `thought` parts and handles Gemma system-prompt/function restrictions. Live WebSocket session uses OkHttp, hardware AEC when available, 16 kHz PCM capture / 24 kHz playback, dedicated audio playback queue/thread, barge-in interruption flush, live input/output transcription, `NON_BLOCKING` device tool calls preserving call IDs, and clean single-path teardown; mic/auto-stop lifecycle keeps `stopSpeaking()` from terminating an active Live call. Settings is reorganized section-wise: **Account & Agents** (profile + merged REET & JARVIS agent picker/edit/activate + tool permissions), **Voice & Gemini Live**, **AI Models & Memory**, **Dashboard & Appearance**, **Permissions, System & Data**, plus a long-press **Hidden Advanced** card (lock screen, haptics, sound effects, proactive check-ins, web search & proxy, Labs & tools, Reset All); secondary voice/persona options are tucked behind long-press and the duplicate `SpecialFeaturesPage` was removed (`SPECIAL_FEATURES` redirects to Persona & Agents). VoxCPM2 remains a long-press advanced alternate (requires server URL). All existing dashboard layout/navigation, telemetry, Gmail metadata-only paths, notification privacy, phone tools, multi-agent modes and no-root/ADB/Shizuku guarantees are preserved. Build green on CI run #75 (`2.0.75` / `versionCode 275`); on-device audio/mic/Settings UX verification is still pending. The Gemini test key used for API verification was exposed — rotate it; `REET_PRESET_GEMINI_KEY` is set in CI and baked into this APK; free-tier quotas may produce 429/503 at runtime.

> **2026-12-28 implementation update (v2.0.60):** **Dual REET AI / JARVIS AI Agent OS + transparent 3D neural particle orbit.** Existing REET AI JARVIS dashboard layout and all tabs are preserved. The core is now a transparent EGL alpha 3D scene (5,600 particles, 7 irregular rotating orbits, energy filaments, 48 shards, volumetric core, radial edge fade) that breathes slowly in READY/IDLE, expands with real mic RMS in LISTENING, adds wave/scan pulses in THINKING/PROCESSING, and reacts to real TTS waveform/amplitude in SPEAKING before smoothly returning to idle; adaptive quality/lifecycle/power-save behavior remains. Dashboard top selector switches **REET AI** (neon pink/magenta warm companion, Neerja Expressive female voice, Personal Companion mode) and **JARVIS AI** (cyan/emerald tactical assistant, Prabhat male voice, System Control mode) with smooth palette/branding morph and no layout changes. Each agent independently owns prompt/personality/custom instructions, response style/language, TTS voice/speed/pitch, model/fallback, tool permissions/capabilities, conversation history (`conversations.agent_id`, per-agent active conversation ID) and activity/status. Dashboard also exposes five Agent Modes: Personal Companion, Intelligent Assistant, System Control Agent, Research Agent, Automation Agent. Tools are permitted only when configured and granted, with Research Agent restricted to a read-only research allow-list; disallowed tools are blocked before execution with logged SAFETY_CHECK denial and truthful failed results. All real Android telemetry, Gmail App Password/OAuth, privacy-safe notifications, voice panel, Skills/Control/Logs/Settings, and no root/ADB/Shizuku/privacy rules are unchanged. Build verified on CI run #60; on-device visual/audio verification is still pending.

> **2026-12-27 implementation update (v2.0.55):** **Gmail App Password + IMAP alternative** — a working Gmail connection path that needs **no Google Cloud Console, OAuth client, consent screen or Gmail API enablement**. Settings → Account offers Option 1 “Gmail App Password”: user enables 2-Step Verification, creates a 16-character Google App Password (`myaccount.google.com/apppasswords`), and enters Gmail address + App Password (spaces allowed). `GmailImapClient.kt` connects to `imap.gmail.com:993` over TLS and runs only `LOGIN`, `STATUS INBOX (UNSEEN)`, read-only `EXAMINE INBOX`, and `FETCH <latest 6> (UID X-GM-THRID FLAGS BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE MESSAGE-ID)])`; **bodies/attachments are never requested or read**. Headers are RFC 2047-decoded and folded/literal responses parsed; rows show sender/subject/time/unread and tap opens the original thread via thread-ID/`rfc822msgid` fallbacks. On success the App Password is stored encrypted via Android Keystore (`SecretsStore` key `gmail_imap_app_password`), restored on app start, refreshed every 2 minutes on the dashboard Voice tab in normal mode, and removed on Disconnect or auth rejection; OAuth remains memory-only. Dashboard **Connect Gmail** opens Settings → Account so both options are visible. Notification-access Gmail rows remain a no-login fallback. Honest limit: live Gmail login still requires the user's own App Password (account must have 2SV; Workspace admins can disable App Passwords); errors are explicit (wrong credential → 16-char App Password/2SV guidance, disabled IMAP, network/timeout), never faked.

> **2026-12-27 implementation update (v2.0.53):** **Gmail OAuth fix** — removed the `REET_GOOGLE_WEB_CLIENT_ID` build gate from Gmail connect. Play Services `AuthorizationClient` authorizes with the Android OAuth 2.0 client registered for package `com.reet.reetu2` + this APK's signing SHA-1, OAuth consent/branding configured, and Gmail API enabled — no GitHub secret or rebuild required for Gmail. Settings → Account now shows the APK package + live signing SHA-1 with Copy buttons, one-time Google Cloud setup steps with direct links (Enable Gmail API, OAuth clients), and actionable `DEVELOPER_ERROR` guidance; Connect Gmail is always enabled (attempts real consent) while notification-access Gmail rows remain a fallback. `REET_GOOGLE_WEB_CLIENT_ID` (or a pasted in-app Web Client ID) is still needed only for optional Google profile Sign-In (`Credential Manager`). `gmail.metadata` + `userinfo.email` scopes, metadata-only REST, and memory-only token are unchanged.

> **2026-12-27 implementation update (v2.0.51):** New default **REET AI JARVIS Dashboard** (cyber pure-black + neon cyan/electric green/amber, landscape 3-column cockpit + adaptive portrait, bottom nav Voice/Skills/Control/Logs/Settings) with real 3D OpenGL ES 3.0 RF particle energy core reacting to live assistant state/mic RMS, live assistant status + waveform, and real Android telemetry panels (battery/temp, RAM, storage, live network speed/graph, CPU usage/graph, CPU/GPU temp only if OS exposes else N/A, GPU renderer/load or N/A, device model, Wi-Fi/mobile/Bluetooth/time/uptime/signal; 1 s normal / 3.5 s eco, paused off-resume). Gmail integration is **metadata-only** (`gmail.metadata` + `userinfo.email`; sender/subject/time/unread, open original thread) with **memory-only** token and honest **NOT_CONFIGURED** guidance until `REET_GOOGLE_WEB_CLIENT_ID` + Android OAuth client are configured. Live notification feed via `NotificationListenerService` keeps app/title/sender only — bodies/snippets never read or stored, sensitive OTP/password titles redacted, original notification opened via PendingIntent. Classic kitten/obsidian HUD remains selectable via Home HUD Mode → Classic Companion; Jarvis Mode selects the cyber dashboard/theme.
>
> **2026-12-27 implementation update (v2.0.49):** **Jarvis Mode** added — persisted toggle plus voice/typed "Jarvis mode on/off", assistant named Jarvis while using existing models, procedural tunnel intro (~3.2 s, tap-to-skip) once per activation, sky-blue/black room + enlarged yellow reactive orb (`JarvisHud`), dark caption card. **Auto-agent switching** expands FreeLLMAPI `auto*` aliases then Groq/keyless Free AI/others, skipping cooling providers (`ProviderCooldownTracker`: 60 s for quota/429/402, 20 s for 5xx/timeout/network/stream; no cooldown for auth/400) and switching only before text is emitted (`Auto · ...` label). Hosted FreeLLMAPI auto-applies only via GitHub Actions secrets baked into `BuildConfig` (proxy OFF for FreeLLMAPI). Phone tools now include `play_music`, `now_playing`, `media_control` (MediaSession/MediaController first), `query_calendar`, direct CalendarContract insert, `add_contact` (T2), `compose_email`, `find_files` (honest permission reporting); Realme/ColorOS apps have no public MCP, so Reetu uses sanctioned Android APIs/intents/MediaSession/Accessibility + guided toggles. Cute articulated cat replaces the static sticker in HUD/overlay; voice command queue supports mid-task instructions; Google Account/profile screen is present but real sign-in awaits `REET_GOOGLE_WEB_CLIENT_ID`. Older quick-chip, permission-pill, transcript, state-label, and ring references below are historical.
>
> **2026-12-26 implementation update (v2.0.40):** Android device `TextToSpeech` is fully removed (provider enum, manifest query, playback fallback). Voice uses the free online **Free Pro Female Voice** with six free Edge neural female voices — default professional `hi-IN-SwaraNeural`, plus `en-IN-NeerjaNeural`, `en-IN-NeerjaExpressiveNeural`, `en-US-AriaNeural`, `en-US-JennyNeural`, `en-GB-HollieNeural` — at neutral 1.0× default pitch (legacy untouched 1.15× pitch migrates once to 1.0×), with optional ElevenLabs and Fish Audio engines and honest errors when synthesis is unavailable. The default AI model is keyless **Free AI** (`free::openai-fast` Pollinations/HF failover) before Groq/user providers. The shipped Home HUD is minimal: pure black canvas with a top-left `Reet Ai` wordmark (tap opens Chat), a top-right Settings gear, and one large real-time 3D golden-orange particle core (native OpenGL ES 3.0, thousands of particles, organic asymmetric living-galaxy shape with no fixed circle/ring/orbit, full 360° X/Y/Z rotation, live mic RMS + TTS waveform/FFT reactivity, adaptive 60 FPS quality, smooth return to idle). Errors/banners use transient `Toast`s; the pending-action `ConfirmSheet` stays. Older quick-chip, permission-pill, transcript, state-label, and ring references below are historical.

**Status:** Product/UX architecture draft for builder agents · **Branch:** `reetu2-docs-spec`
**App name:** Reetu2.0 · **Persona:** Reetu (female, Hinglish-first) · **Package (proposed):** `com.reetu.ai`
**Grounding:** Every capability below maps to code that already exists in `reet-ai/app/src/main/java/com/reet/ai/` (noted as `reet-ai/...`). New work is explicitly marked **NEW**.

---

## 1. Vision & persona

**Vision.** An Iron-Man Jarvis-like everyday phone assistant that actually gets things done on a normal, non-rooted Android phone by voice. Reetu listens, acts, and confirms in a calm, professional, minimal interface — not a chatbot wrapper.

**Persona: Reetu.**
- **Voice:** calm, warm, efficient, quietly confident. Speaks like a competent chief-of-staff, not a girlfriend or a mascot.
- **Language:** Hinglish-first (Hindi grammar in Latin script mixed with English tech nouns), full Devanagari Hindi and Indian English. Mirror the user's language; keep replies in the same language mix as the command.
- **Brevity:** spoken replies are **one or two short sentences, ≤ 25 words**, and lead with the outcome ("Brightness 40% kar diya."). Details go in UI cards, never in speech.
- **No romance.** Remove `reetPersonaEnabled`, the "girlfriend" prompt in `ChatEngine.buildSystemPrompt`, `MemoryEngine.DEFAULT_REET_FACTS`, and romantic `FACT_PATTERNS` (`gf`, `girlfriend`, `muhje like`, etc.). Reetu is a trusted assistant; user memories are preferences/routines/people — never a fabricated backstory.
- **Honesty:** never claim an action happened unless `PhoneExecutionResult.ok == true`. Permission gaps are stated once, with the next step ("Accessibility off hai — Permissions Center kholun?").
- **Address:** user may call her Reetu or Reetu2.0; UI uses "Reetu". No third alias cycle (`Reet · Reetu · Reetly` in `ReetFloatingPetService`).

**What we keep from `reet-ai`:** chat engine, streaming, Markdown, provider stack, local SQLite + DataStore, Keystore secrets, TTS, accessibility automation, permission hub, quick tile, floating overlay, quick settings tile.
**What we change:** persona and default facts; visual design system (see `UI_DESIGN.md`); command routing becomes deterministic-first with a structured tool loop; provider failover becomes an ordered chain; wake-word/hands-free flow becomes an explicit foreground service with honest limits; Settings and Permissions are promoted to first-class screens.

---

## 2. Target device & operating envelope

| Item | Constraint |
| --- | --- |
| Device | Realme phone, **Android 17 (ColorOS)**, non-rooted, single primary user |
| Security posture | EMI **Device Owner** is active; Developer Options, USB debugging, ADB, Shizuku and root are blocked |
| Consequence | No `su`, no `adb`, no Shizuku, no hidden `WRITE_SECURE_SETTINGS`, no privileged APIs. Everything must work with **normal permissions + user-granted special permissions** |
| Build | Kotlin + Compose, `minSdk 33`, `compileSdk 36` (same as `reet-ai/app/build.gradle.kts`), single activity, `allowBackup=false` |

**Special permissions Reetu depends on** (already declared in `reet-ai/app/src/main/AndroidManifest.xml`; status queried by `phone/PermissionHub.snapshot`):

| Permission / capability | Used for | Fallback if not granted |
| --- | --- | --- |
| AccessibilityService (`ReetAccessibilityService`) | Read screen node tree, tap by text/index/region, scroll/swipe, type into focused field, submit, global actions, QS tile taps | Explain once, open Accessibility settings; block screen/automation tools |
| Draw over other apps (`SYSTEM_ALERT_WINDOW`) | Floating orb over other apps | Use Quick Settings tile + app HUD only |
| Modify system settings (`WRITE_SETTINGS`) | Brightness, auto-rotate, screen timeout, ringer mode where applicable | Open display settings; report not done |
| Notification policy access (`ACCESS_NOTIFICATION_POLICY`) | DND on/off, ringer mode | Open DND access screen |
| Device Admin (`ReetDeviceAdminReceiver`) | Lock screen | Accessibility `GLOBAL_ACTION_LOCK_SCREEN`; else open power dialog |
| Battery unrestricted | Keep foreground voice/overlay service alive | Warn battery may drop; no fake reliability |
| Runtime: Mic, Notifications, Contacts, Phone, Camera, Location, Bluetooth, Media | Voice input, reply-ready notices, contact lookup, direct call, flashlight, context | Each feature degrades with a clear, specific message |
| Usage stats / all-files access | Optional, not required for P0 | Do not request by default; add only for P2 features |

**Android 17 / ColorOS rules to design for:**
1. **Foreground services:** long-running listening/orb work uses `foregroundServiceType="specialUse"` (already used by `ReetFloatingPetService`) plus a visible low-importance notification. Microphone-while-background needs `FOREGROUND_SERVICE_MICROPHONE` and must be started while the app is visible; add both types on one fused service (**NEW** manifest permission + service type). If ColorOS revokes the service, the notification and HUD state must say "listening paused", never pretend.
2. **No direct Wi-Fi / Bluetooth / mobile-data / hotspot / airplane toggles** for normal apps on modern Android. Use system panels (`Settings.Panel.ACTION_WIFI`, `ACTION_INTERNET_CONNECTIVITY`, `ACTION_VOLUME`) and a guided Quick Settings path; label these as "guided", not "instant".
3. **ColorOS battery management** can freeze background work. Battery-unrestricted is a P0 onboarding ask with an honest explanation; no auto-start hacks.
4. **Screenshot / lock screen / power dialog** are available via accessibility global actions or Device Admin, not MediaProjection hacks.
5. **No silent SMS/call.** `CALL_PHONE` allows direct call only after confirmation; SMS and WhatsApp are composed/prefilled and the user presses send. Do not add `SEND_SMS`.
6. **Settings panels** (`Settings.Panel.*`) can be re-routed or restyled by ColorOS; after opening a panel, verify with a short accessibility read (one retry) before claiming the toggle changed.

---

## 3. Voice command catalog (P0 / P1 / P2)

**Tool names** are the canonical `PhoneActionCall.tool` values executed by `phone/PhoneControlManager.kt`. Existing tools are reused as-is; **NEW** tools are additive and must be added to the executor, `ChatEngine` tool prompt, and unit tests together.

### P0 — must ship (works with fast-path + tool loop from day one)

| Intent | Tool (existing unless NEW) | Example phrasings (Hinglish / हिन्दी / English) | Notes |
| --- | --- | --- | --- |
| Open app | `open_app` | "WhatsApp kholo", "YouTube चालू करो", "open Instagram" | Uses launcher label match + `APP_ALIASES`; unknown app → say so, offer `list_apps` |
| Close app | `close_app` | "Instagram band karo", "ये ऐप बंद करो", "close Chrome" | Background kill is best-effort; current app uses Recents dismiss; report exactly what happened |
| List apps | `list_apps` | "kaun kaun se apps hain", "installed apps batao" | Compact card list, not spoken in full |
| Global nav | `global_action` | "back", "पीछे जाओ", "home jao", "recents kholo", "notification dekho", "quick settings kholo", "screenshot lo" | `back|home|recents|notifications|quick_settings|screenshot|lock_screen` |
| Read screen | `read_screen` | "screen pe kya hai", "स्क्रीन पढ़ो", "read screen" | Feeds LLM loop; show summary card, not raw node dump |
| Tap | `tap_text`, `tap_node`, `tap_region`, `tap_xy` | "Send pe tap karo", "teen number wale pe click karo", "screen ke beech me touch karo" | Prefer `tap_text`; coordinates only when user gives them or node index was just read |
| Scroll / swipe | `scroll`, `swipe` | "niche scroll karo", "upar scroll karo", "next page swipe karo" | Node scroll first, gesture fallback (already implemented) |
| Type / send | `type_text`, `press_send` | "type karo main aa raha hoon", "likho 'kal milte hain' aur send karo", "send dabao" | Never type into password fields; skip if node is `isPassword` (**NEW** guard) |
| Brightness | `set_brightness` | "brightness 40% karo", "brightness kam karo" (relative → derive current), "set brightness to 60%" | Manual mode only; requires `WRITE_SETTINGS` |
| Volume / mute | `set_volume` | "volume 30%", "aawaz badhao", "mute karo", "alarm volume full" | Streams: media/ring/alarm/notification |
| DND | `set_dnd` | "DND on karo", "do not disturb चालू करो", "silent mode on" | Requires notification policy access; clarify ON maps to `INTERRUPTION_FILTER_PRIORITY` |
| Flashlight | `toggle_flashlight` | "torch jalao", "flashlight off karo", "टॉर्च बंद करो" | Camera permission + torch hardware check |
| Media control | `media_control` | "pause karo", "agla gaana", "previous song", "resume music" | Media key dispatch works on active session |
| Lock screen | `lock_device` | "phone lock karo", "screen lock karo", "फ़ोन लॉक करो" | Device Admin preferred, accessibility fallback |
| Open settings panel | `open_settings` | "wifi settings kholo", "Bluetooth settings kholo", "display settings kholo", "battery settings" | Maps to sanctioned `Settings.Panel` / `Settings.ACTION_*`; guided |
| Device status | `device_status` | "battery kitna hai", "phone status batao", "storage kitni bachi hai" | Battery %, charging, free RAM/storage already computed |
| Alarm / timer | `set_alarm`, `set_timer` | "7 baje ka alarm lagao", "सुबह 6:30 का अलार्म", "10 minute ka timer lagao" | Uses `AlarmClock.ACTION_SET_*`; exact-alarm permission declared; verify result string |
| Open URL / web | `open_url` | "google pe kya hai search karo", "open youtube.com" | For factual questions route to web-search LLM path, not a browser open |
| Dial / call | `dial_number`, `call_number` | "9876543210 pe call karo", "Rahul ko phone lagao" | Prefill dialer always; direct call only after spoken confirm (see §4) |
| SMS composer | `compose_sms` | "9876543210 ko SMS likho: main aa raha hoon" | Opens `smsto:` with body; user taps send |
| WhatsApp chat | `open_whatsapp` | "WhatsApp pe 98765... ko message bhejo: aa raha hoon" | Opens `wa.me` chat with prefilled text; do not claim "sent" |
| Remember fact | `remember_fact` (**NEW**) | "yaad rakho mujhe subah 6 baje uthna hai", "remember that my office starts at 10", "याद रखो मेरा birthday 5 मार्च है" | Deterministic extractor + explicit tool; writes to local memory DB and confirms "Yaad rakh liya." |
| Quick silent path | `matchDirectCommand` (in `PhoneActionProtocol.kt`) | Any unambiguous short command above | Executes without an LLM round-trip when Phone Control + auto-execute are ON |

### P1 — next (LLM tool loop, guided flows, richer memory)

| Intent | Tool | Example phrasings | Notes |
| --- | --- | --- | --- |
| Auto-rotate | `set_auto_rotate` (**NEW**) | "auto rotate band karo", "rotation lock karo", "auto-rotate on" | `Settings.System.ACCELEROMETER_ROTATION` under `WRITE_SETTINGS`; report state; UI card |
| Screen timeout | `set_screen_timeout` (**NEW**) | "screen timeout 30 second karo", "screen 2 minute pe band ho" | `Settings.System.SCREEN_OFF_TIMEOUT`; clamp 15s–10min; `WRITE_SETTINGS` |
| Ringer mode | `set_ringer_mode` (**NEW**) | "phone silent karo", "vibrate mode karo", "ringtone wapas chalu karo" | DND policy access; distinct from `set_dnd`; confirm silent can hide alarms unless `STREAM_ALARM` overridden |
| Guided Wi-Fi / Bluetooth / data / airplane / location / hotspot | `quick_toggle` (**NEW**, guided) | "Wi-Fi on karo", "Bluetooth band karo", "mobile data off karo", "airplane mode on", "hotspot chalu karo", "location on karo" | Sequence: `performGlobal("quick_settings")` → accessibility find tile by label → tap → verify label/state if readable → honest result or "Quick Settings me tile nahi mila, panel khola hai". Never claim a toggle that wasn't verified. Airplane/hotspot/location often need user tap → confirm step |
| Battery detail | `get_battery` (**NEW**) | "battery kitni hai", "kitni charge bachi hai" | Battery % + charging + temperature (if exposed) + battery saver state; keep `device_status` for full stats |
| Calendar event | `create_calendar_event` (exists) | "kal 3 baje meeting calendar me daalo", "कल 10 बजे डेंटिस्ट appointment" | Uses `CalendarContract` insert intent; title/time parsed; user still saves on calendar UI unless permission added |
| Reminder | `set_reminder` (**NEW**) | "15 minute me yaad dilana chai", "remind me at 5 to call mom" | Local AlarmManager + notification (`POST_NOTIFICATIONS`); survives process death; P1 stores in SQLite |
| Calls by contact | `find_contact` → `call_number` / `dial_number` | "papa ko call karo", "Rahul Sharma ko phone lagao" | Resolve contact; if multiple matches show picker card; direct call needs confirmation |
| WhatsApp by contact | `find_contact` → `open_whatsapp` | "mummy ko WhatsApp karo ki late aaunga" | Opens chat with prefilled body; UI card shows "Tap send in WhatsApp" |
| Notes | `save_note` (**NEW**) | "note banao: doodh aur bread lana hai", "note save karo list ..." | Local `notes` table in `ReetDatabase`; not a reminder; spoken confirm |
| Web search / info | `ChatEngine` + web search (existing) | "aaj ka mausam kaisa hai", "best laptop under 50k batao", "latest news on ..." | Answer with citations card; requires configured search provider (`Tavily`/`Brave`/custom) or model knowledge with honest "live search off" note |
| YouTube / Spotify play | `play_youtube`, `play_spotify` (existing) | "YouTube pe Arijit Singh ka gaana chalao", "Spotify pe lo-fi play karo" | Uses direct watch URL / search + autoplay; if search page opens, say so |
| Clipboard | `read_clipboard` (existing) | "clipboard me kya hai", "jo copy kiya hai padho" | Privacy: show in card, do not echo sensitive text aloud by default |
| Multi-step tasks | tool loop (existing `ChatViewModel.generateReply`, `phoneAgentMaxSteps`) | "WhatsApp kholo aur Rahul ko 'aa raha hoon' bhejo" (stops before send); "settings me jao aur brightness 20 karo" | Detect chains with `looksMultiStepPrompt`; cap rounds at 6; observe screen after UI-changing steps; stop on risk gate |
| Memory list / edit | `MemoryRepository` + Memory screen | "tum kya yaad rakhti ho", "mera naam yaad karo ...", "ye memory delete karo" | List card; delete via UI or `forget_fact` (**NEW**, P1) with confirm |

### P2 — later / opportunistic (do not block launch)

| Intent | Tool / approach | Examples | Caveat |
| --- | --- | --- | --- |
| Routines | `run_routine` (**NEW**, local) | "good night routine chalao", "subah ka routine" | Composed P0/P1 tools + confirm for risky steps; fully local |
| Read notifications | NotificationListenerService (**NEW**) | "kya notifications aaye hain", "WhatsApp pe kya aaya" | Separate user-granted listener; privacy-sensitive; opt-in only |
| Actual WhatsApp send | accessibility-loop over wa.me composer (**NEW**, gated) | "WhatsApp pe bhej do ..." | Risk-tier 2: always read back recipient + message; never silent |
| Calendar agenda | `read_calendar` (**NEW**, requires `READ_CALENDAR`) | "aaj ka schedule batao", "kal kya meetings hain" | Runtime permission + dedicated reader |
| Hotspot/airplane direct | `quick_toggle` enhanced | "flight mode on karo" | Still guided/verified; no privileged API |
| Memory cloud sync | `cloud/CloudMemorySync.kt` (existing, off) | "memory backup karo" | Optional, off by default; local-only is the default promise |
| Multi-turn confirmations | `pending_confirmation` state in service | "haan kar do", "cancel" | Needed for T2 actions initiated by voice |
| Clipboard write / share sheet | `ClipboardManager` / `ShareUtils` | "ye result copy karo" | Allow UI-only copy; no background clipboard reads |

**Fast-path rules.** Extend `PhoneActionProtocol.matchDirectCommand` with a normalization layer (lowercase, Devanagari→Latin transliteration table for common verbs, number words `ek/do/paanch` and `7 baje`, percent parsing). Fast-path matches only single unambiguous intents with no conjunctions (`aur`, `and`, `then`, `fir`); everything else goes to the LLM tool loop. If the command includes a question mark or "kya/kaise/kab/kaun", never fast-path. Both fast-path and LLM paths must call the same `PhoneControlManager.execute` and use the same confirmation gate.

---

## 4. Feedback, errors & confirmation policy

### Risk tiers

| Tier | Examples | Policy |
| --- | --- | --- |
| **T0 auto** | Open/close app, brightness, volume, flashlight, media, scroll/tap/type, read screen, DND, alarm/timer, remember fact, battery/status, calendar insert (user still saves), SMS/WhatsApp composer open | Execute immediately in hands-free mode; show compact action card; speak short outcome |
| **T1 auto + visible undo/alternative** | Screen timeout, auto-rotate, notes, reminders, memory delete (soft undo 5s) | Execute; UI card confirms and offers edit; memory delete requires UI confirm when not voice-confirmed |
| **T2 confirm first** | Direct call (`call_number`), hang up, send message via accessibility, wiping/deleting memory, changing DND off when alarms may be affected, closing an app with unsaved work (best-effort detection from screen), any multi-step destructive chain | Speak concise confirm ("Rahul ko call kar doon?"), wait for yes/no; show ConfirmSheet; timeout 8s = cancel. In non-hands-free chat, an explicit tap on Confirm is required |
| **T3 refuse / redirect** | Reading passwords/OTP, typing into password fields, disabling Device Admin/lock, changing system security settings, anything requiring root/ADB/Shizuku, bulk message sending | Refuse briefly and explain; offer the safe alternative (open settings / dialer) |

### Spoken feedback templates (Hinglish, adapt language automatically)

- **Success:** `"{Outcome}."` Examples: "WhatsApp khol diya.", "Brightness 40% kar di.", "Torch on.", "Alarm 7:00 baje laga diya."
- **Partial / guided:** "Wi-Fi panel khol diya — tile nahi mila, yahin se on kar do." / "WhatsApp me message likh diya, tu send daba de."
- **Missing permission:** "Accessibility off hai, isliye tap nahi kar sakti. Permissions Center kholo?" (Open center only on confirmation or if user said yes.)
- **Execution failure:** "Tap nahi hua — screen pe 'Send' nahi mila." Never "Done." on failure.
- **LLM/provider failure:** "AI se jawab nahi aa raha. Settings me provider check karo, ya offline commands abhi bhi chalenge." (Fast-path still works offline.)
- **Empty/unknown speech:** "Samajh nahi aaya, phir se bolo." after 1 retry, then stop listening.
- **Action that opened a screen requiring user input:** "SMS khol diya, send tu kar de." Never claim sent.
- **Success card:** every executed tool appends a concise card line using the tool's human label and outcome, replacing the raw `**Phone Actions**` Markdown footer in chat.
- **No double-speaking:** outcome is spoken from `PhoneExecutionResult.message` (shortened), not from model prose that may hallucinate; LLM prose is only spoken when there were no actions.

### Concrete policy rules
1. Confirmation is enforced in one place (`ActionGate`**NEW**) used by fast-path, tool loop, and overlays; never rely on the prompt alone.
2. If `PhoneExecutionResult.ok == false`, mark the card failed and speak the failure reason; do not let the LLM "rephrase" it as success.
3. Never echo OTP/password/content from password nodes; mask `isPassword` nodes in `readCurrentScreen`.
4. After a UI-changing action, re-read screen once before a follow-up step; cap delay 650ms (`ChatViewModel` already does this).
5. Stop button / new voice command interrupts TTS immediately (`TtsPlayer.stopPlaybackOnly`).

---

## 5. Agent architecture

```
Wake paths ──► ReetuVoiceService (FGS: specialUse + microphone) ──► STT (SpeechRecognizer / optional offline)
   │ tile, orb, app HUD, optional wake word                              │
   ▼                                                                     ▼
Orb overlay / Voice HUD  ◄── state: IDLE LISTENING THINKING ACTING SPEAKING ── CommandRouter
                                                                              │ 1. normalize → fast-path (PhoneActionProtocol)
                                                                              │ 2. else LLM tool loop (ChatEngine + tools)
                                                                              ▼
                                                          ActionGate (risk tier / confirmation)
                                                                              │
                                                                              ▼
                                                    PhoneControlManager.execute → ReetAccessibilityService / system APIs
                                                                              │ PhoneExecutionResult
                                                                              ▼
                                              UI ActionCards + TTS (short outcome) + MemoryEngine + SQLite history
```

### 5.1 Wake word & hands-free flow

**Reality check.** Android `SpeechRecognizer` (`voice/SpeechInput.kt`) is one-shot, requires an active recognition session, usually needs network on OEM engines, stops after silence, and Android 17 restricts background mic access. There is no free, reliable, always-on wake word with `SpeechRecognizer`. Design accordingly:

- **P0 trigger paths (no wake word):**
  1. **Tap the floating orb** (`ReetFloatingPetService` restyled as Reetu orb; overlay permission) → starts listening.
  2. **Quick Settings tile** (`ReetQuickTileService`, label "Reetu") → opens app in Voice HUD mode and starts listening after mic check.
  3. **In-app HUD / Chat mic button** (`VoiceModeScreen`, chat composer mic).
  4. Optional later: headset/Bluetooth media button hook and long-press home where available (do not rely on it).
- **P1 optional wake word ("Hey Reetu"):** new `ReetuWakeWordService` foreground service (`specialUse` + `microphone`) with a small **offline** keyword spotter running in short cycles only when enabled by the user, screen on or charging, with a persistent notification "Reetu listening for 'Hey Reetu'". On detection: start `SpeechRecognizer` for the command. If the spotter/model is unavailable or ColorOS kills it, show "Wake word paused" in the orb/notification and fall back to orb/tile. Never silently keep the mic hot. Provide a clear toggle in Settings → Voice & wake word, default **OFF**.
- **Foreground service:** one `ReetuVoiceService` handles orb + listening session (merge `ReetFloatingPetService` logic; keep `ReetQuickTileService` starting the activity with `EXTRA_OPEN_VOICE`). Notification actions: Talk, Stop, Hide. If mic permission or overlay is missing, the notification and HUD explain which one.
- **Listening UX:** tap orb → LISTENING (mic opens, partial transcript streams into HUD); end-of-speech or 1.5s silence → THINKING; fast-path result may skip THINKING straight to ACTING; then SPEAKING; back to IDLE. Tap while LISTENING cancels. While SPEAKING, tap interrupts TTS and starts LISTENING.
- **Battery & privacy:** no wake word by default; a single ongoing notification is always visible when listening/orb is active; no background recording storage — audio is only sent to the configured STT/provider when a command is recognized.

### 5.2 Pipeline: deterministic fast-path + LLM tool loop

- **Normalize:** trim, lowercase for matching, strip wake phrase, transliterate common Devanagari verbs, expand number words, detect language. Keep original text for the LLM.
- **Fast-path:** `PhoneActionProtocol.matchDirectCommand` (extended) returns `PhoneActionCall(tool, args)` for unambiguous P0 commands. Execute via `ActionGate → PhoneControlManager.execute`, write a local assistant message, speak the outcome. No model call, works offline (except network-dependent tools like YouTube lookup).
- **LLM tool loop:** reuse `ChatViewModel.generateReply` + `ChatEngine.reply` with `phoneAgentMaxSteps` (default 6, cap 6). Keep the compact tag wire format compatible with existing code and refine it:
  - Emit `[[REET_ACTION: {"tool":"open_app","args":{"app":"WhatsApp"}}]]` (existing parser in `ai/PhoneActionProtocol.kt`). **NEW:** accept an optional `"id"` and `"risk"` field; ignore unknown keys; keep pure-Kotlin `parseActionJson` JVM-testable.
  - Visible prose must be short and must not contain action JSON; `stripControlTagsForDisplay` removes tags during streaming and TTS.
  - After executing tool calls, return a structured feedback turn: tool, ok, short message, and a fresh `readCurrentScreen` when accessibility is on and another step is needed. Stop when the model emits no action tags or a step limit is reached; the final spoken line comes from the action outcomes, not a second model call.
  - Tool allowlist is dynamic: only expose tools whose permission prerequisites are satisfied (e.g. no `tap_*` without Accessibility), and always include `device_status`/`open_settings` as safe fallbacks.
  - Prompt file: move the tool catalog out of the hardcoded string in `ChatEngine.buildSystemPrompt` into `ai/ToolCatalog.kt` (**NEW**) with name, description, args schema, risk tier, required permissions; generate the prompt from it so executor, prompt and tests cannot drift.
- **Memory:** remove the romantic prompt and seeded facts. `MemoryEngine` keeps explicit patterns ("yaad rakho", "remember that", "note kar lo") and preference/routine facts only (`my name is`, `mujhe ... pasand hai`, `mera routine`, dates the user shares). Explicit `remember_fact` tool and fast-path write directly. Retrieval stays keyword overlap + recency, capped at 24 facts in the prompt (`buildSystemPrompt`), all local SQLite (`data/ReetDatabase.kt`, `MemoryRepository`). Memory screen can edit/delete; cloud sync stays OFF by default.
- **History:** local SQLite conversations/messages; sanitize turns to last 24 (`ChatEngine.sanitizeTurns`); keep streaming partial saves (`ChatViewModel.stop`); no account, no telemetry, `allowBackup=false`.

### 5.3 Streaming & TTS

- Stream text deltas from `ChatEngine` (existing `onDelta` throttled at 60ms) for chat; for voice HUD, buffer to the first sentence boundary or ~120 chars, then start TTS so latency feels low.
- Strip control tags, Markdown, action footers and citations before speaking via `NeuralTtsUtils.prepareSpeechText` (extend to strip the new action card format).
- **Spoken text is outcome-first:** for action turns, speak `PhoneExecutionResult` summary; for info turns, speak the first 1–2 sentences or ≤ 25 words, with "details chat me hain."
- Voice engine order (updated 2026-12-26): user-selected `EDGE_FREE` (default Free Pro Female Voice, free online Hindi+English female voices — default `hi-IN-SwaraNeural`, plus `en-IN-NeerjaNeural` / `en-IN-NeerjaExpressiveNeural` / `en-US-AriaNeural` / `en-US-JennyNeural` / `en-GB-HollieNeural`, neutral 1.0× pitch default) → optional ElevenLabs female voice when a key is available; `FISH_AUDIO` retries `EDGE_FREE` → ElevenLabs when keyed; Android device `TextToSpeech` is removed entirely, and synthesis failures show an honest error instead of a silent device fallback. Respect `voiceSpeed`, `speechLanguage`; stop playback on new listen/stop.
- Haptic/tone cue on start/end listening only if system ringer isn't silent.

### 5.4 Provider failover (ordered chain)

Replace the single `fallbackModelKey` retry in `ChatEngine.reply` with an explicit ordered chain (new `ProviderChain` in `ai/ProviderFactory.kt` or `ai/ProviderChain.kt`), advancing only if the current provider emitted **zero** characters:

1. **Free AI, no key** — `ProviderType.FREE` (`FreeAiProvider`: Pollinations `openai-fast` → Hugging Face `Llama 3.2 3B` / `Gemma 2 2B` with cooldown; respects 1-request concurrency).
2. **Preset Groq** — `GROQ` with `BuildConfig.PRESET_GROQ_KEY` or user-saved Groq key from `SecretsStore`, model `openai/gpt-oss-20b` or `llama-3.3-70b-versatile`.
3. **User providers** — Gemini (`GEMINI`), OpenRouter (`OPENROUTER`, default `google/gemma-4-31b-it:free`), other `OPENAI_COMPATIBLE` base URL, OpenAI, or custom endpoint, in the order the user arranges in Settings.
4. **Optional backend proxy** (`backend/reet_proxy.py`, existing `ProxyConfig`) when enabled.
5. **Clear error** — "AI jawab nahi de pa raha. Settings → AI providers me key/connection test karo." Fast-path phone commands still execute.

Rules: never fabricate a reply; no silent switch after partial stream; surface which provider answered in a subtle model pill in Chat only; `Test connection` remains per provider; timeouts per attempt (connect 8s, first token 20s); log only status codes, never keys. Free-tier concurrency: queue voice/chat turns one at a time (disable Send while `isStreaming`).

---

## 6. Overnight execution roadmap (builder agents)

Milestones are ordered; each is mergeable and verifiable. Two lanes can run in parallel after M1: **Lane A = agent/phone**, **Lane B = voice/UI**. Do not merge persona changes without the memory cleanup in M2 (privacy/consistency).

| Milestone | Lane | Scope & target files | Definition of Done |
| --- | --- | --- | --- |
| **M0 — Fork & rebrand** | both | Copy `reet-ai/` to new `reetu/` (or new flavour module); rename app label to "Reetu2.0", package `com.reetu.ai`, icon/strings; strip `Reet · Reetu · Reetly` cycle, pet cat UI, romantic prompt/facts; remove unused Cloud sync from Settings UI (keep DB code) | Builds (`assembleDebug`); no "Reet AI"/"girlfriend" strings in UI; existing unit tests updated and green |
| **M1 — Design tokens & shell** | B | Rework `ui/theme/Theme.kt` to tokens in `UI_DESIGN.md`; replace `Components.kt` primitives (`TopBar`, `StatusPill`, `SettingsCard`, `PermissionRow` etc.); `MainActivity` routes: Home HUD, Chat, Permissions, Settings, Memory, About | Screens compile with new shell; dark AMOLED base everywhere; font scale respected; no blue `#2563EB` leftovers |
| **M2 — Memory & persona cleanup** | A | `MemoryEngine.kt`: remove `DEFAULT_REET_FACTS` romance, romantic `FACT_PATTERNS`; add explicit `remember_fact`/`forget_fact`; `ChatEngine.buildSystemPrompt` new Reetu system prompt; `Memory` screen wired to `MemoryRepository`; migration clears old seeded facts | Unit tests for extracted facts (positive/negative); "yaad rakho..." saved and retrieved; old romance facts not re-seeded |
| **M3 — Tool catalog & risk gate** | A | `ai/ToolCatalog.kt` (NEW) with all P0+P1 tools, args, risk tier, required permissions; `PhoneControlManager`: add `remember_fact`, `set_auto_rotate`, `set_screen_timeout`, `set_ringer_mode`, `quick_toggle` (guided+verify), `get_battery`, `set_reminder`, `save_note`; `ActionGate` (NEW); password-node guard in `ReetAccessibilityService.readCurrentScreen`; update `ChatEngine` prompt to generate from catalog | JVM tests for catalog↔executor parity, parser, risk tier classification; manual P0 tools pass on device; T2 actions blocked without confirm |
| **M4 — Deterministic fast-path** | A | Extend `PhoneActionProtocol.matchDirectCommand`: Devanagari normalization, relative brightness/volume, number words, time parsing (`7:30`, `saade 7`), `remember_fact`, `get_battery`; fast-path goes through `ActionGate`; `PhoneActionProtocol` remains JVM-pure | Unit tests: ≥ 40 phrasing cases across Hinglish/Hindi/English, false-positive negatives (questions, chit-chat, "Reetu kaun ho") |
| **M5 — Voice HUD, service & overlay** | B | `ReetuVoiceService` (FGS specialUse + microphone; notification Talk/Stop/Hide); restyle `ReetFloatingPetService` orb (state-driven, 6 states); `VoiceHudScreen` replacing `VoiceModeScreen` (orb, transcript, 4 quick chips, permission pill, state text); `ReetQuickTileService` label "Reetu"; `SpeechInput` improvements (language auto for `hi-IN`/`en-IN`, error mapping, silence cancel); interruption wiring | Manual: tap orb → speak → action → spoken outcome on non-rooted target; states match `UI_DESIGN.md`; no mic use when IDLE; battery drain measured over 10 min listening |
| **M6 — Provider chain & TTS** | A | `ProviderChain` ordered failover; `ChatEngine` uses it; remove single-fallback assumption in `SettingsScreen`; TTS sentence-chunking and outcome-first speech; `NeuralTtsUtils` strip new cards; test connection per provider | JVM tests for chain order/skip rules with fake providers; manual failover by disabling provider / invalid key / airplane mode; no double answers |
| **M7 — Permissions Center & Settings** | B | `PermissionsScreen` (grouped rows, live `PermissionHub.snapshot` on resume, "Grant all" sequential flow, guided hints for each special permission); `SettingsScreen` restructure (AI providers/models/keys, Voice & wake word, Persona, Agent, Data, About); remove empty/legacy pages (`Explore`, `Library`, `Image`, `Projects`) from primary nav or hide behind "Labs" | Manual: every row status flips after returning from system screen; Grant all walks through permissions without claiming auto-grant; Settings fits 360dp width |
| **M8 — Wake word (optional) & polish** | B | `ReetuWakeWordService` with offline spotter gated by setting (default OFF); orb overlay polish; haptics; reduce-motion; accessibility labels; crash-proofing; README/help | Manual: wake word triggers only when enabled; notification visible; fallback tile/orb works when service killed; TalkBack passes HUD/Chat/Permissions |

---

## 7. Acceptance test checklist

### JVM unit tests (`app/src/test/...`, extend `ReetUnitTests.kt`)
- [ ] `PhoneActionProtocol.extractActionTags`: plain tag, multiple tags, tag inside stream, incomplete trailing tag stripped, unknown extra keys ignored.
- [ ] `matchDirectCommand`: open/close app, brightness % & relative, volume up/down/mute, DND on/off, torch on/off, flashlight Hindi, scroll up/down, type and send, alarm/timer time parsing, remember fact Hindi/Hinglish/English, battery query; **negatives**: questions ("YouTube kaise chalao?"), chit-chat, "Reetu kaun ho", multi-step with "aur".
- [ ] Devanagari normalization: "ब्राइटनेस 40% करो", "टॉर्च जलाओ", "व्हाट्सएप खोलो".
- [ ] `ToolCatalog` ↔ `PhoneControlManager` switch parity; every tool has risk tier + permission prerequisites; no T3 tool reachable from LLM allowlist.
- [ ] `ActionGate`: T0 allowed, T2 needs confirmation, T3 refused, confirmation expiry cancels.
- [ ] `MemoryEngine`: explicit remember patterns saved; pure questions and romance templates not saved; dedupe via `stableDocId`; retrieval caps 24.
- [ ] `ProviderChain`: fails over only at zero emitted chars; order Free → preset Groq → user provider; emits clear error when all fail.
- [ ] `NeuralTtsUtils.prepareSpeechText` strips action tags/card markdown/citations; never speaks JSON.
- [ ] `PermissionHub` snapshot mapping (device test/instrumentation where Context is needed).

### Manual device checks (Realme, Android 17, non-rooted, ColorOS, EMI Device Owner active)
1. Fresh install → Home HUD asks for mic/notifications contextually; no developer options/ADB/root path is required or attempted anywhere.
2. Permission flow: deny Accessibility → tap command explains and opens Permissions Center; grant via system screen → status flips to ON after resume; "Grant all" walks through each permission and stops when user leaves the flow.
3. Speech: tap orb → LISTENING; speak Hinglish "brightness 40% karo" → ACTING → SPEAKING "Brightness 40% kar di."; device brightness changes; card shows `Set brightness → 40%`.
4. Offline fast-path: turn on airplane mode after model call? Confirm open app/torch/DND still work with no network; LLM question shows clear provider error.
5. Hindi Devanagari command "टॉर्च जलाओ" toggles torch.
6. Guided toggle: "Wi-Fi band karo" opens Quick Settings, taps tile, verifies; if tile missing, honest message. Never reports success on failure.
7. Direct call: "papa ko call karo" resolves contact, asks "Call kar doon?", cancel = no call; confirm = dialer/call starts. SMS/WhatsApp compose only, no send claim.
8. Multi-step: "Settings kholo aur display me jao" executes two steps max, reads screen, stops cleanly. "WhatsApp kholo aur Rahul ko hi bhejo" stops before send (T2).
9. Memory: "yaad rakho mera roll number 21BCE1234 hai" → "Yaad rakh liya." → Memory screen shows it → app restart → ask "mera roll number kya hai" → answered from memory. Delete works. No romantic backstory.
10. Provider failover: disable Free AI and all keys → clear error, fast-path still works; add invalid Groq then valid user provider → chain lands on the valid one; stream is not duplicated.
11. TTS: new command interrupts speech immediately; no JSON/tags read aloud; speech speed and neutral pitch setting respected; honest online TTS error when offline (no Android device TTS).
12. Overlay & tile: orb appears only with overlay permission; tile "Reetu" opens HUD; hide stops orb service; foreground notification always visible while listening.
13. Chat: streaming, stop saves partial, regenerate, copy, Markdown/code render, action cards inline, long conversation scroll respects manual scroll.
14. Battery: 30 min idle with orb visible (no wake word) shows no excessive drain; enabling wake word shows persistent notice and measurable battery note.
15. Rotation/insets: HUD and Chat usable at 360dp width and with keyboard open; font scale 1.3 does not clip.
16. Reboot/process death: reminders/alarms still fire; orb does not auto-start without user action; memory persists.

---

## 8. Open questions & risks (need decisions)

1. **Wake word engine:** approve a small offline spotter dependency (e.g. Vosk/Porcupine) vs. keeping P0 tap-only and shipping wake word as opt-in beta. Recommendation: tap-only P0, opt-in P1.
2. **Preset Groq key distribution:** shipping a shared key in CI (`REET_PRESET_GROQ_KEY`) means it can be extracted; confirm budget/quota and rotate policy, or require user keys only.
3. **Guided QS toggles on ColorOS:** ColorOS Quick Settings tile labels may differ by locale/theme; confirm on the target device whether tile labels are readable via accessibility or if panel-open is the only reliable path.
4. **App close semantics:** `killBackgroundProcesses` does not force-stop; decide whether "close app" means navigate home + dismiss recents (current) and say so, or remove the claim for third-party apps.
5. **Cloud memory sync:** keep fully off (recommended) or retain optional Firebase sync from `cloud/CloudMemorySync.kt`; impacts privacy copy and About page.
6. **Direct SMS sending:** explicitly out of scope (no `SEND_SMS`); confirm product accepts compose-only.
7. **Package name / repo layout:** new `reetu/` Gradle project vs. rebrand inside `reet-ai/`; affects CI workflow and release keystore.
8. **Reminders storage:** local AlarmManager + notification is P1; confirm exact-alarm access on target (Android 14+ `SCHEDULE_EXACT_ALARM` is denied by default for new installs — may need `USE_EXACT_ALARM` or inexact fallback).
