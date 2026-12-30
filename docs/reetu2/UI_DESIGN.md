# Reetu2.0 — Minimal UI Design System

> **2026-12-30 implementation update (icon, green JARVIS theme, grid Settings):** Launcher, monochrome themed, status-bar and in-app `ReetuMark` branding now use a minimal geometric Gemini-style mark — a single precision gradient ring around a sculpted 4-point AI spark with a small companion micro-spark on pure black, no cartoon faces or busy orbit clutter. JARVIS AI palette is restored to cyber cyan/emerald green (`#00F0FF` primary, `#00FF88` secondary) across tokens, shaders, GL floating orbit, overlay, HUD, dashboard, agent badges and `PersonaAgentScreen`; sky blue (`#38BDF8`/`#7DD3FC`) is removed. Settings root is now a 2-column grid of icon tiles grouped as **Account & Agents**, **Intelligence, Voice & Monitor**, **System, Privacy & Tools**, **Quick Controls** and long-press **Hidden Advanced**, with spring press feedback on `SettingsGridCard`/`SettingsQuickToggleCard`, animated borders/toggles and eased fade+slide+scale transitions between sub-pages and main screens. All prior routes, toggles, deep-link Back behavior and long-press protection are preserved. Build verified on CI run #102 (`2.0.102`, `versionCode 302`, build job 4m39s); on-device icon/theme/Settings verification pending.

> **2026-12-29 implementation update (v2.0.78, audit UX sweep):** No layout or visual redesign. Deep-linked Settings pages now exit via Back instead of dropping to Settings root; `ReetuSelectionRow` matches canonical option codes and truncates long values with ellipsis; display/voice/character sliders update local drag state and commit only on release; long-press advanced card exposes TalkBack click/long-click labels; the Gemini Live duplex toggle is active only under `GEMINI_LIVE` engine and shows a disabled explanation under VoxCPM2 (switching engine away clears duplex); all Voice selection rows report canonical codes; HUD key-check is pending-aware and stop/exit paths reset continuous listening/session state. Outdated Settings path hints across the UI now point to the real sections (`Settings → AI Models & Memory → AI providers & models`, `Settings → Voice & Gemini Live → Voice, Gemini Live & Speech`, `Settings → Hidden Advanced (long-press) → Web search & proxy`, `Settings → Permissions, System & Data → Permissions & System Access`, `Settings → Account & Agents → Sign in / profile`, `Settings → REET & JARVIS Agents`). Build `2.0.78` green on CI run #78; on-device Settings long-press/slider/back UX verification pending.

> **2026-12-29 implementation update (v2.0.76, audio output + language):** Voice output now uses the media path on the **built-in bottom main loudspeaker** (explicit speaker preference) with full track volume and a 10 dB `LoudnessEnhancer`, instead of communication/earpiece routing, so REET/JARVIS replies are clearly audible from the main speaker. Both agents' Live instructions understand and answer in Hindi/Hinglish/English matching the user's message. Visuals/layout unchanged. Build `2.0.76` green on CI run #76.

> **2026-12-29 implementation update (v2.0.75, supersedes Settings/Voice details below):** Settings is now **section-wise** — root sections **Account & Agents** (profile + merged REET & JARVIS agent picker/edit/activate + tool permissions, replacing the old separate Persona/Special Features tabs), **Voice & Gemini Live**, **AI Models & Memory**, **Dashboard & Appearance**, and **Permissions, System & Data** (permissions, Start on Boot, notifications, background voice listening, data & usage, security & app lock, about). Non-essential options live in a single **Hidden Advanced** card revealed by **long-press** (`LongPressAdvancedCard`, hint text "Long-press"): lock screen, vibrate on tap, sound effects, proactive check-ins, web search & proxy, Labs & tools, Reset All Settings. Secondary Voice options (Gemini Live/TTS model & gender-isolated female/male voice pickers, VoxCPM2 alternate, wake word/speed/pitch etc.) and Persona advanced options are also behind long-press. Duplicate `SpecialFeaturesPage.kt` was deleted; legacy `SettingsStartPage.SPECIAL_FEATURES` redirects to Persona & Agents. Voice UI exposes Gemini Live duplex / Gemini 3.8 TTS as default and strictly gendered voices for REET AI (female default Aoede; Achernar/Despina) vs JARVIS AI (male default Charon; Alnilam/Algenib), with Live transcript/status on the orb/dashboard and VoxCPM2 only as a long-press advanced alternate. All existing dashboard/HUD visual structure, bottom tabs and long-press behavior elsewhere are unchanged. On-device visual verification of the long-press cards and Settings hierarchy remains pending.

> **2026-12-25 implementation update (supersedes older details below):** The shipped theme is **Obsidian Gold** (pure AMOLED `#000000` + monochrome chrome + real-time 3D golden-orange particle core, see `OBSIDIAN_GOLD_THEME.md`), not the early cyan palette. The Home HUD is **minimal**: pure black canvas with only a top-left `Reet Ai` wordmark (tap opens Chat), a top-right Settings gear, and a large centered 3D particle core (tap to talk/stop/cancel). No quick-command chips, permission health pill, state label, transcript line, mic button, Open-chat button, cards or persistent banners — errors/banners use transient `Toast`s (pending-action `ConfirmSheet` stays). Android Device TTS is removed — voice uses **Free Pro Female Voice** (six free online Edge neural female Hindi/English voices; default professional Swara at neutral 1.0× pitch) or optional **ElevenLabs** / **Fish Audio**, and the core reacts to live mic RMS and TTS waveform/FFT data.

**Status:** Design spec for builder agents · **Branch:** `reetu2-docs-spec` · Companion to `PRODUCT_SPEC.md`
**Grounding:** Existing UI lives in `reet-ai/app/src/main/java/com/reet/ai/ui/` (`theme/Theme.kt`, `components/Components.kt`, `chat/*`, `voice/VoiceModeScreen.kt`, `settings/SettingsScreen.kt`, `settings/SpecialFeaturesPage.kt`) and `phone/ReetFloatingPetService.kt`.

---

## 1. Design intent

Reetu2.0 should feel like a **calm instrument panel**, not a chat app with a mascot. The user talks; Reetu acts; the screen shows just enough to trust what happened.

**Five principles**
1. **Voice first, silence as luxury.** The Home HUD is mostly empty. One orb, one line of state, one transcript. Chrome appears only when the user reaches for it.
2. **One accent, semantic color only elsewhere.** Color is information: accent = Reetu is active/present; green/amber/red = outcome. No rainbow accents, no gradients for decoration, no emoji-led UI.
3. **AMOLED black as canvas.** True black background, layered near-black surfaces separated by 1 px hairlines, not drop shadows.
4. **Action is visible.** Every executed tool renders a discrete step card (`Set brightness → 40% ✓`); every failure renders an honest amber/red card.
5. **Soft motion, hard clarity.** Animations explain state changes (≤ 260 ms) and never delay reading or input; motion can be disabled.

**Not:** a ChatGPT clone (no left sidebar of hundreds of chats, no giant composer card, no marketing banners), not a neon "gamer HUD", not glassmorphism everywhere.

---

## 2. Color tokens

Base palette is **icy cyan on AMOLED black**. Cyan is chosen over warm gold because: it stays legible and calm on pure black at all sizes, reads as "system/technical trust" (Jarvis-like) without the financial/luxury cue of gold, is distinct from `reet-ai`'s old blue `#2563EB` / `#3B82F6`, works with the existing semi-transparent overlay windows (the current `ReetFloatingPetService` uses `#EE05070D` + blue stroke), and leaves amber/red free for confirmation and failure.

| Token | Hex | Usage | Contrast on `#05070A` |
| --- | --- | --- | --- |
| `bg` | `#05070A` | App canvas, HUD backdrop | — |
| `bgOverlay` | `#F205070A` (95% alpha) | Floating orb window background | — |
| `surface1` | `#0B1016` | Cards, chat user bubbles, sheets | ~1.1:1 (decorative) |
| `surface2` | `#111821` | Elevated rows, action cards, inputs | ~1.3:1 (decorative) |
| `surface3` | `#18212C` | Pressed/hover, selected row fill | — |
| `hairline` | `#1E2A36` | 1dp borders, dividers | — |
| `textPrimary` | `#F1F5F9` | Body, titles | 17.6:1 |
| `textSecondary` | `#94A3B8` | Subtitles, metadata | 7.6:1 |
| `textMuted` | `#5E6E80` | Hints, disabled | 3.7:1 (large/non-essential only) |
| `accent` | `#6EE7F2` | Orb active ring, primary button, links, focus ring | 13.4:1 |
| `accentSoft` | `#12303A` | Accent-tinted fills (selected chip, badge bg) | — |
| `accentInk` | `#04222A` | Text/icon on solid accent | 12.9:1 |
| `success` | `#4ADE80` | Successful action step, granted permission | 10.6:1 |
| `warning` | `#FBBF24` | Guided/partial outcome, missing permission, T2 confirm | 11.2:1 |
| `danger` | `#F87171` | Failed action, destructive confirm, errors | 7.1:1 |

**Rules:** max one accent hue; tint surfaces with `accentSoft`, never gradients; status colors appear only on glyphs, thin rails, and small pills — never as full card backgrounds. Hardcode no colors in feature code; expose as `ReetuColors` (Material3 `ColorScheme` mapping: `primary=accent`, `background=bg`, `surface=surface1`, `surfaceVariant=surface2`, `onSurface=textPrimary`, `onSurfaceVariant=textSecondary`, `outline=hairline`, `error=danger`).

---

## 3. Typography

System font stack (Roboto on Android, automatic Noto Sans Devanagari for Hindi) — no downloaded fonts in P0. Weight and spacing carry hierarchy; Devanagari line heights are 2–4 sp taller so Hinglish/Hindi never clips.

| Style | Size / line height | Weight | Tracking | Use |
| --- | --- | --- | --- | --- |
| `display` | 30 / 38 sp | 500 | -0.4 sp | Rare: About name, onboarding title |
| `title` | 22 / 30 sp | 500 | -0.2 sp | Screen titles (Chat, Permissions, Settings) |
| `section` | 12 / 16 sp | 600 | +1.0 sp, UPPERCASE | Group headers ("AUTOMATION", "AI PROVIDER") |
| `body` | 16 / 25 sp | 400 | 0 | Chat messages, primary controls |
| `bodySmall` | 14 / 22 sp | 400 | 0 | Row subtitles, transcripts secondary |
| `label` | 13 / 18 sp | 500 | 0 | Buttons, chips, tabs |
| `meta` | 12 / 16 sp | 500 | +0.2 sp | Status pills, timestamps, model label |
| `mono` | 13 / 20 sp | 400 | 0, tabular | Code blocks, tool IDs in expanded cards, battery/time values |
| `hudState` | 13 / 18 sp | 600 | +2.4 sp, UPPERCASE | Orb state label (`LISTENING`) |

Font scale setting applies 0.85×–1.30× as in `Theme.kt`; layouts use wrapping text, never fixed heights for text rows.

---

## 4. Spacing, grid, shape

- **Base unit 4 dp.** Spacing scale: `4, 8, 12, 16, 20, 24, 32, 48`.
- **Screen margin:** 20 dp horizontal (HUD), 16 dp (lists/chat). **Gutter:** 12 dp between cards; 8 dp between chips.
- **Max content width:** 600 dp centered on tablets/foldables; HUD orb stays centered.
- **Top bar:** 56 dp height, transparent on HUD, `bg` with bottom hairline on list screens. System bars edge-to-edge (`safeDrawingPadding` as in `MainActivity`).
- **Touch targets:** minimum 48 × 48 dp; chips 40 dp tall with 8 dp vertical padding gap.
- **Radii:** `sm 10` (inputs, chips), `md 14` (action cards, rows), `lg 20` (sheets, message bubbles), `xl 28` (bottom sheets top corners), `pill 999` (status pills, mic button). Orb is a circle.
- **Elevation:** none. Depth = value step (`surface1` → `surface2` → `surface3`) + `1 dp` hairline. Only the floating orb and bottom sheets may use a faint outer glow (`accent` at 8–12% alpha, 24 dp blur radius max) — glass/blur is limited to the orb halo and sheet scrim, never on cards.

---

## 5. Motion language

All timings use `FastOutSlowInEasing`-style ease-out; respect Settings → Reduce motion (system animator scale or app toggle) by jumping to end states.

| Moment | Spec |
| --- | --- |
| **Orb pulse — IDLE** | Scale 0.96 ↔ 1.00 over 4.0 s reverse loop; halo alpha 0.10 ↔ 0.18; ring 1.5 dp at 45% accent |
| **Orb — LISTENING** | Ring expands 1.0 → 1.14 every 1.4 s while mic is hot; inner glow follows mic RMS (clamped 0.2–0.9); state label crossfades in 160 ms |
| **Orb — THINKING** | Two 90° arcs rotate around the ring at 900 ms/rev, opposite directions, accent 85%; core dims to 60% brightness |
| **Orb — ACTING** | Ring collapses to a solid 2 dp stroke and flashes once per tool step (scale 1.0 → 1.06 → 1.0, 180 ms); step cards appear with 180 ms fade + 8 dp rise, staggered 60 ms |
| **Orb — SPEAKING** | 5–7 radial ticks around the lower arc animate height on a 220 ms loop (amplitude from TTS state only — no fake audio FFT); core glow 0.35 ↔ 0.55 |
| **State transition** | Label + transcript crossfade 160 ms; orb morph 220 ms; never block input during transition |
| **Screen transitions** | HUD ↔ Chat: fade + 12 dp upward settle 200 ms; pushed screens: 180 ms horizontal slide (8%) + fade |
| **Streaming text** | Append only; no per-character fade; blinking caret 1 s step-end in accent |
| **ConfirmSheet** | Scrim `#CC000000`, sheet slides up 220 ms, drag-to-dismiss enabled; auto-cancel ring shrinks over 8 s for T2 voice confirmations |
| **Haptics** | Orb tap: `VIRTUAL_KEY` light; permission granted / action success: `CONFIRM` light; T2 confirm request: two short `CLOCK_TICK`; failure: `REJECT` only if not in silent mode |

---

## 6. Component inventory (Compose)

| Component | File (target) | Spec |
| --- | --- | --- |
| `ReetuOrb` | `ui/hud/ReetuOrb.kt` | Canvas, 176 dp diameter inside 240 dp box; states IDLE/LISTENING/THINKING/ACTING/SPEAKING; solid `surface1` core with `accent` ring; no face, no cat ears. Tappable 48 dp+ area |
| `StateLabel` | `ui/hud/StateLabel.kt` | `hudState` style, `textSecondary`; IDLE shows "TAP TO TALK" only when no transcript |
| `TranscriptLine` | `ui/hud/TranscriptLine.kt` | Centered, `body`, max 2 lines, `textPrimary`; partial words in `textSecondary` italic? No italic for Devanagari — use 60% alpha |
| `QuickChip` | `ui/components/QuickChip.kt` | Pill, `surface2` + `hairline`, 13 sp label, leading 16 dp icon optional; pressed → `surface3`; max 4 on HUD |
| `ActionStepCard` | `ui/chat/ActionStepCard.kt` | 1 dp `hairline` rail in `success`/`warning`/`danger`, `surface2`, radius 14; line 1: human label + arrow + value; line 2: tool id + duration in `meta`; tap expands raw args/result (mono) |
| `ActionTimeline` | `ui/chat/ActionTimeline.kt` | Vertical stack of `ActionStepCard`s inside an assistant message; step connector 1 dp `hairline`; max 6 collapsed, "Show all" beyond |
| `PermissionRow` | `ui/permissions/PermissionRow.kt` | 56 dp min height; status dot (8 dp) + title + one-line "why" + trailing pill/button (`Grant` accent outline, `Open` text, `On` success dot). Tap = primary action |
| `PermissionHealthPill` | `ui/hud/PermissionHealthPill.kt` | Small pill `surface2`: dot (success if all P0 ready, warning if partial) + "5/8 ready" + chevron; opens Permissions Center |
| `ConfirmSheet` | `ui/components/ConfirmSheet.kt` | Title (`Call Rahul?`), detail (`+91 98••• •••10`), Cancel (text) + Confirm (solid accent or danger), voice countdown ring; replaces `AlertDialog` for T2 actions |
| `MicButton` | `ui/components/MicButton.kt` | 64 dp circle; IDLE solid accent with `accentInk` mic icon; LISTENING `surface2` with accent ring + square stop icon; 120 ms scale 0.94 press |
| `TopBar` | `ui/components/TopBar.kt` | 56 dp, optional back icon, title `title` 22 sp, actions; no shadow |
| `StatusPill` | reuse `ui/components/Components.kt` | Restyle: `meta` style, `surface2` bg, hairline border, 6 dp vertical padding; semantic containers `accentSoft`/amber 12%/danger 12% |
| `InlineBanner` | reuse `BannerBar` | Restyle to `surface2` + semantic left rail; auto-dismiss 4 s for success, persistent for errors |
| `EmptyState` | reuse `EmptyState` | Icon 28 dp in `textMuted`, title `body` 16 sp, message `bodySmall`; no illustrations |
| `MarkdownText` | reuse `ui/markdown/Markdown.kt` | Restyle code blocks to `surface1`, inline code `surface2`, links `accent` underlined; keep all block support |
| `SettingRow` | `ui/settings/SettingRow.kt` | 56–72 dp row, optional leading icon 20 dp `textSecondary`, title `body`, subtitle `bodySmall` `textSecondary`, trailing value (`textSecondary`) or switch (accent track) |

---

## 7. Screen-by-screen layout

### 7.1 Home / Voice HUD (start screen)

```
┌────────────────────────────────────────────┐   bg #05070A, edge-to-edge
│  Reetu                         [history]   │   ← 56dp top row: wordmark 16sp medium + chat icon
│                                            │
│                                            │
│               ╭──────────╮                 │
│            ╭──┤   ORB    ├──╮              │   ← 176dp orb centered; 240dp halo box
│            ╰──┤ 176 dp   ├──╯              │      upper third (~28% from top)
│               ╰──────────╯                 │
│               TAP TO TALK                  │   ← hudState 13sp tracked
│                                            │
│        "brightness 40% karo"               │   ← transcript: max 2 lines, body 16sp
│                                            │
│                                            │
│   ┌ Battery ┐ ┌ Open WhatsApp ┐            │   ← 3–4 quick chips, wrap 2 rows
│   ┌ Brightness 40% ┐ ┌ Read screen ┐       │      (contextual: show 3 most useful + More)
│                                            │
│                                            │
│              ( ● 5/8 ready › )             │   ← PermissionHealthPill, bottom above mic
│        ┌───────────────┐                   │
│        │   MIC / STOP  │                   │   ← 64dp MicButton, 20dp from bottom inset
│        └───────────────┘                   │
└────────────────────────────────────────────┘
```

- **States:** IDLE ("TAP TO TALK", orb pulse, mic filled accent, no transcript); LISTENING ("LISTENING" + partial transcript, mic shows stop square, no quick chips — they fade to give space); THINKING ("THINKING…", last transcript stays 60% alpha); ACTING (shows inline step summary under transcript, e.g. "Opening WhatsApp…"); SPEAKING ("SPEAKING" + shown reply text up to 2 lines, mic becomes "interrupt" with small stop badge; a "Open chat" text button appears).
- **Quick chips** are static P0 examples until memory personalizes them: `Battery status`, `Open WhatsApp`, `Brightness 40%`, `Read screen`; tapping a chip runs it exactly like speech.
- **Permission pill** reflects P0 readiness (`accessibility + overlay + mic` required; optional others listed as "+N optional"). Hidden while all P0 are on. Tapping opens Permissions Center.
- **Permission context banner** appears only when a command fails for lack of permission: one line above the pill, amber rail, `Open Permissions`.
- **Floating overlay** (`ReetuOrbOverlay`, replaces `FloatingPetAvatarView`): 56 dp orb in a 72 dp touch window, `TYPE_APPLICATION_OVERLAY`, draggable, snaps to nearest edge, tap toggles listening, long-press opens a 3-item mini menu (Talk, Open chat, Hide). Overlay reflects the same 5 orb states with reduced detail (ring + core only). Background `#F205070A`, 1 dp accent ring at 50%.

### 7.2 Chat

```
┌────────────────────────────────────────────┐
│ ←   WhatsApp                      ⋮        │  TopBar 56dp: back (to HUD), title, overflow
├────────────────────────────────────────────┤
│                                            │
│                        ┌────────────────┐  │  user bubble: surface1, radius 20/20/20/6
│                        │ Rahul ko message│  │  max width 78%, body 16sp, right aligned
│                        │ bhejna hai     │  │
│                        └────────────────┘  │
│                                            │
│  Reetu · 10:42                             │  assistant: NO bubble; thin 2dp accent
│  WhatsApp khol diya. Ab contact chuno.    │  left rail only while speaking? (see note)
│  ┌──────────────────────────────────────┐  │
│  │ ● Open app → WhatsApp          ✓     │  │  ActionStepCard (success rail)
│  │   open_app · 1.2s                    │  │
│  └──────────────────────────────────────┘  │
│  ┌──────────────────────────────────────┐  │
│  │ ● Tap → Rahul                        │  │  ActionStepCard (warning: not found → retry)
│  └──────────────────────────────────────┘  │
│  [Copy] [Read aloud] [Retry]   ← appear on  │
│                                  long-press│
│                                            │
│  ┌───────────────────────────────────────┐ │  Composer: surface1, hairline, radius 20
│  │ Message Reetu…                        │ │  placeholder textMuted
│  │  ＋   🎙                     [ ➤ ]     │ │  ＋ 44dp · mic 44dp · send 48dp accent
│  └───────────────────────────────────────┘ │  gap 12dp above nav inset
└────────────────────────────────────────────┘
```

- **Message rendering:** user right bubble `surface1` (no accent fill); assistant left, **no bubble** — text directly on `bg` for a clean Jarvis feel, with a 2 dp vertical rail in `accent` at 35% alpha only for the actively speaking message. Model label only on assistant messages as `meta` `textMuted` ("Reetu · 10:42").
- **Action cards are first-class:** for any turn with tool calls, `ActionTimeline` renders under the text (collapsed summary "3 steps · 2 ok" is NOT used; always show up to 4 rows, expand for more). Failed rows show reason inline in `bodySmall` (`No visible item matching "Rahul"`). While executing, the active row shimmers along its rail (motion 600 ms) instead of a spinner.
- **Inline confirmations:** T2 actions insert a `ConfirmSheet` above composer or an inline card with Cancel/Confirm buttons (for text chat) — never rely on model prose alone.
- **Voice affordances:** mic alongside composer starts inline listening; partial transcript appears as placeholder text in the field (as `SpeechInput` already streams partials); tapping mic while listening cancels; a small speaker toggle on assistant messages reads aloud (replaces the 6-icon hover row); while TTS plays, the message's rail pulses and composer mic becomes "interrupt".
- **Attachments (P1, preserved from `Composer.kt`):** `＋` opens the same bottom sheet, restyled: Image, Camera, File, Audio. Chips sit above the composer, 36 dp tall, removable.
- **Markdown/code:** `MarkdownText` reused; code blocks `surface1`, 1 dp hairline, 12 dp radius, copy icon in header; tables horizontal-scroll; links `accent`; no bullet-style bloat.
- **Overflow (⋮):** Rename, Pin, Archive, Export (share TXT/PDF), Delete. History list: tapping history icon on HUD opens a full-height sheet (not a permanent drawer) grouped by date, search field at top, row height 64 dp, swipe-left reveals Pin/Delete. Long-press chat for Rename/Pin/Archive/Delete as today.
- **Empty state:** no "What can I help you with?" hero; show the three latest chats + "Start with a quick command" chips linking to HUD commands.

### 7.3 Permissions Center

```
┌────────────────────────────────────────────┐
│ ←   Permissions                            │
│                                            │
│  5 of 8 required ready          [Grant all]│  ← summary card surface1: progress bar 4dp accent
│  ▓▓▓▓▓▓▓▓▓▓▓▓▓▓▓░░░░░                      │     + "Grant all" secondary button (guided)
│                                            │
│  AUTOMATION                                │  ← section label 12sp
│  ● Accessibility            [ Open    › ] │  ← PermissionRow: on = success dot + "On"
│    Read screens, tap, type, navigate       │
│  ○ Overlay                  [ Allow   › ] │  ← off = outline button launches system screen
│    Floating orb over other apps            │
│  ○ Modify system settings   [ Allow   › ] │
│  ● Notification access      [ On        ] │  DND / ringer
│  ○ Device Admin             [ Enable  › ] │  Lock screen
│                                            │
│  COMMUNICATION                             │
│  ● Microphone               [ On        ] │
│  ○ Notifications            [ Allow   › ] │
│  ○ Contacts                 [ Allow   › ] │
│  ○ Phone calls              [ Allow   › ] │
│                                            │
│  BACKGROUND & OPTIONAL                     │
│  ○ Battery unrestricted     [ Allow   › ] │  "Keeps listening reliable"
│  ○ Camera (torch)           [ Allow   › ] │
│  ○ Bluetooth                [ Allow   › ] │
│  ○ Location                 [ Allow   › ] │
│                                            │
│  STORAGE (optional, P1+)                   │
│  ○ Usage access · Files · Media            │  collapsed "Only for app history & attachments"
└────────────────────────────────────────────┘
```

- **Data source:** one `PermissionHub.snapshot(context)` (existing `phone/PermissionHub.kt`) refreshed on `Lifecycle.Event.ON_RESUME` — the current `SpecialFeaturesPage` already does this; promote it to a top-level screen with its own view model state (`PermissionsUiState`).
- **Row behavior:** status is live (`PermissionSnapshot`). Tapping a granted row expands two lines: what it's used for + "Open system settings". Tapping an ungranted row triggers the correct sanctioned intent: runtime permissions use `RequestMultiplePermissions` (mic, notifications, contacts, phone, camera, location, bluetooth, media — same list as `SpecialFeaturesPage` lines 197–209); special permissions call `PermissionHub.openAccessibilitySettings/openOverlaySettings/openWriteSettings/openDndSettings/openBatteryOptimizationSettings`; Device Admin uses `ReetDeviceAdminReceiver.requestActivationIntent`; Bluetooth/location also request runtime where applicable.
- **Row anatomy:** 64 dp min height, 20 dp title, 14 sp `textSecondary` "why" line, trailing control 48 dp touch. Status: `● success` on, `○ warning/muted` off. Never show a disabled fake toggle.
- **"Grant all" flow:** a guided bottom sheet, one permission at a time in priority order (Accessibility → Overlay → Battery → DND → Device Admin → runtime group → optional). Each step shows *why*, a single `Open setting` button that fires the intent, and a "Done, next" button; the sheet re-checks `PermissionHub` on resume. Runtime permissions are requested in one batch first. It must **never** claim a grant before the system screen returns with `granted`. If the user leaves mid-flow, progress persists (derived from snapshot).
- **Guided hints for hard screens:** Accessibility service name shown as "Reetu — Phone Assistant" with the exact Settings path; ColorOS battery screen note ("Set Reetu to Allow background activity"); overlay note ("Allow display over other apps").
- **PermissionHealthPill count** uses P0 set = Accessibility, Overlay, Mic, Battery (4 required) plus Notifications, DND, Modify settings, Device Admin (recommended) → display "n/8 ready".

### 7.4 Settings

Single scrollable settings root with a 2-column icon-tile grid grouped by section; sub-pages open in-place with eased fade/slide/scale (260 ms) and Back returns to the parent/root (or exits when deep-linked). The earlier single-column root (11 cards) and `SpecialFeaturesPage`'s four tabs are folded into **Permissions** (separate screen) and **Settings → AI & Agent**; the historical single-column sketch below documents the information architecture.

```
┌────────────────────────────────────────────┐
│ ←   Settings                               │
│                                            │
│  AI & VOICE                                │
│  ┌──────────────────────────────────────┐  │
│  │ AI provider       Free AI + 2 keys   │  │  → Providers page: list with status dot,
│  │ Active model   Free AI Fast · Free AI │  │    Test connection, reorder failover,
│  │ Failover order    Free → Groq → …    │  │    masked keys (Keystore), add provider
│  │ Voice             Swara (Hindi+EN)   │  │  → Voice page: engine, voice, speed, autoplay
│  │ Wake word         Off (beta)         │  │    toggle + explainer + sample "Hey Reetu"
│  └──────────────────────────────────────┘  │
│  PERSONA & AGENT                           │
│  ┌──────────────────────────────────────┐  │
│  │ Reply style       Concise            │  │  Concise / Balanced / Detailed
│  │ Language          Hinglish (auto)    │  │
│  │ Multi-step agent  On · max 6 steps   │  │
│  │ Auto-execute      On                 │  │  T0 auto; T2 always confirms
│  │ Memory auto-save  On                 │  │  link to Memory
│  └──────────────────────────────────────┘  │
│  PERMISSIONS                               │
│  ┌──────────────────────────────────────┐  │
│  │ Permissions            5/8 ready  ›  │  │  opens Permissions Center
│  └──────────────────────────────────────┘  │
│  DATA & APP                                │
│  ┌──────────────────────────────────────┐  │
│  │ Memory                 12 facts   ›  │  │
│  │ Export chats · Clear local data   ›  │
│  │ Privacy & security (app lock)     ›  │
│  │ About Reetu2.0          2.0.0     ›  │
│  └──────────────────────────────────────┘  │
└────────────────────────────────────────────┘
```

- **AI providers page:** each provider row shows label, model, status dot (`Ready` / `Needs key` / `Off`), and drag-handle or up/down order control for the failover chain (Free AI always first unless user toggles it off). Tapping opens the existing provider editor dialog (restyled: label, base URL, model id, API key, `Test connection` button with inline result line, Save). Web search and image settings remain under "More AI settings" (P1) — not on the main root.
- **Voice page:** TTS engine selector (Free Pro Female Voice / ElevenLabs / Fish Audio), six-voice free female picker (default Swara), speed slider (0.8×–1.4×, default 1.0) and neutral 1.0× default pitch, "Speak voice replies" and "Auto-play all replies" switches, wake word switch with explicit battery/privacy note and disabled state if mic not granted. Android device TTS is removed. (Home HUD updated 2026-12-25: no quick-command chips or permission health pill; a single Settings icon at top opens all settings.)
- **Controls:** switches use accent track; rows 56 dp; section labels `section` style; sub-pages keep `TopBar` with back. No tab chips (removes the horizontal `FilterChip` tab row from `SpecialFeaturesPage`).

### 7.5 Memory

```
┌────────────────────────────────────────────┐
│ ←   Memory                 [+ Add fact]    │
│  ┌──────────────────────────────────────┐  │
│  │ Search memory…                       │  │  surface1 input, 44dp
│  └──────────────────────────────────────┘  │
│  [All] [About you] [Preferences] [Routines]│  filter chips, single row, scrollable
│                                            │
│  ┌──────────────────────────────────────┐  │
│  │ My name is Paresh                   │  │  title/body body 16sp
│  │ About you · saved 2d ago         ⋮   │  │  meta textMuted; ⋮ Edit / Delete
│  └──────────────────────────────────────┘  │
│  ┌──────────────────────────────────────┐  │
│  │ Prefers chai without sugar          │  │
│  │ Preferences · said in chat       ⋮   │  │
│  └──────────────────────────────────────┘  │
│                                            │
│  Stored on this device only. Cloud sync off│  footer bodySmall textSecondary
│  Memory is editable and deletable anytime. │
└────────────────────────────────────────────┘
```

- Rows: `surface1`, radius 14, 12/16 dp padding, 8 dp gap. Tap opens inline edit (fact text + category selector chips: About you / Preferences / Routines / Contacts / Other). Delete shows an inline swipe or overflow confirm — no modal for single delete.
- Source shown as "said in chat" vs "you asked Reetu to remember"; never show internal tags (`[[REET_MEMORY]]`). Add fact creates a memory through `MemoryRepository.saveFact` with normalized `docId`; duplicate facts show "Already remembered".
- Empty state: "Reetu hasn't saved any memories yet. Say 'yaad rakho…' or add one here." Max list 500 with search; no cloud/Firebase UI in P0.

### 7.6 About

Simple centered column: `ReetuOrb` small (72 dp, IDLE), "Reetu2.0" `display`, version + build (`2.0.0 · build N`) `meta`, one-line positioning "Your on-device voice assistant for everyday phone tasks." Then three cards: **Privacy** ("Chats and memories stay on this device. No account, no telemetry. API keys are encrypted in Android Keystore. `allowBackup=false`."), **Device access** (summary list linking to Permissions Center), **Open-source licenses** (scrollable text page, reuse existing notices) and **Reset** (clear chats, memories, settings with confirm dialog). No social links, no marketing.

---

## 8. What to reuse, restyle, replace from `reet-ai`

| Existing asset | Decision | Detail |
| --- | --- | --- |
| `ui/theme/Theme.kt` (`ReetTheme`, `AccentColor` six palettes) | **Replace** | New `ReetuTheme` with fixed icy-cyan token set in §2; keep `fontScale` and `animations` (`LocalAnimationsEnabled`) plumbing; drop six-accent picker in Settings (single accent). |
| `ui/components/Components.kt` — `SimpleTopBar`, `StatusPill`, `SectionHeader`, `SettingsCard`, `PreferenceRow`, `EmptyState`, `BannerBar`, `ConfirmDialog`, `RenameDialog`, `TypingDots`, `ReetLogo` | **Restyle + split** | Keep APIs where cheap; move to new primitives in §6. `ReetLogo` → `ReetuMark` (minimal ring dot, cyan on black, no gradient "R" tile). `ConfirmDialog` stays for text confirmations; add `ConfirmSheet` for voice/T2. `TypingDots` kept for THINKING in chat. `PreferenceRow` → `SettingRow`. |
| `ui/voice/VoiceModeScreen.kt` (waveform + transcript card + chips + mic) | **Replace** | New `ui/hud/VoiceHudScreen.kt`: orb-centered, no language chip rail on HUD (language lives in Settings; auto-detect), waveform integrated into orb ticks, transcript minimal. Keep the permission request pattern and `SpeechInput` wiring. |
| `phone/ReetFloatingPetService.kt` (cat avatar, nickname cycle, emoji menu) | **Replace visuals, reuse service skeleton** | Keep foreground notification + `TYPE_APPLICATION_OVERLAY` + drag/snap logic; replace `FloatingPetAvatarView` with `ReetuOrbOverlayView` drawing `ReetuOrb` states; menu becomes 3 text rows (Talk, Open chat, Hide) in `surface2` + hairline. Remove emojis/nickname cycle. Merge into `ReetuVoiceService`. |
| `phone/ReetQuickTileService.kt` | **Reuse** | Change label to "Reetu", icon to orb glyph; same `EXTRA_OPEN_VOICE` flow. |
| `ui/chat/ChatScreen.kt` (ModalNavigationDrawer, header, model picker, attachment sheet) | **Restyle / simplify** | Remove permanent drawer; history becomes sheet; top bar minimal; model picker moves to Settings (show model name as `meta` in top bar overflow only if multiple providers). Keep attachment picker logic and scroll behavior. |
| `ui/chat/MessageRow.kt`, `Composer.kt` | **Restyle** | Keep streaming, edit, regenerate, copy, feedback plumbing where retained; new bubble/rail styling, action card rendering from tool events (replace raw `**Phone Actions**` Markdown), mic inline partial transcript, restyled attachment sheet. |
| `ui/markdown/Markdown.kt` | **Reuse** | Keep renderer; update colors/typography via theme tokens. |
| `ui/settings/SettingsScreen.kt` pages (`ProvidersPage`, `WebImagePage`, `VoiceSettingsPage`, `AboutPage`, `DataPage`) | **Reuse logic, restructure nav** | Providers dialog logic, Test connection, masked keys, voice voice/speed controls, data export/clear, About licenses all reused. Root regrouped per §7.4; drop Explore/Library/Image/Projects links from Settings. |
| `ui/settings/SpecialFeaturesPage.kt` (4 tabs, hero card, permissions, Reet persona & memory) | **Split & replace layout** | Permissions → `PermissionsScreen`; memory → `MemoryScreen`; persona → Settings "Persona & Agent" (no romance labels, no cloud/Firebase section); delete hero card and tab chips. Reuse `PermissionsTab` intent calls and memory CRUD calls. |
| `ui/explore`, `ui/library`, `ui/image`, `ui/projects`, `ui/sidebar` | **Remove from primary nav** | Out of scope for Reetu2.0 P0–P1; keep files or move to "Labs" only if cheap, never on HUD/Chat/Settings root. |
| `ui/markdown`, `security/SecretsStore.kt`, `data/ReetDatabase.kt`, repositories | **Reuse as-is** | Only DB migration for notes/reminders/memory cleanup where required. |

---

## 9. Accessibility & device-fit checklist

- Contrast: `textPrimary` on `bg`/`surface1` ≥ 17:1; `textSecondary` ≥ 7:1; accent text on `bg` ≥ 13:1; never use `textMuted` for body. Status uses icon/dot + text, never color alone ("On" / "Off", ✓ / ! glyphs).
- Every interactive element ≥ 48 dp, has `contentDescription`; orb announces "Reetu, idle. Double tap to talk" and state changes politely via `liveRegion`.
- Reduce motion: orb crossfades, no rotation/scanning, no parallax; app `animations=false` and system animator scale 0 both respected.
- Keyboard/switch access: all HUD controls focusable in order (orb → chips → permission pill → mic); Chat composer retains focus; ConfirmSheet traps focus and restores on dismiss.
- Devanagari/Hinglish: all text styles scale with fontScale; transcript max lines grows rather than clipping at 1.3×; buttons never truncate ("Grant all" allowed to wrap or shrink to 12 sp label).
- Edge-to-edge: HUD bottom controls use `navigationBarsPadding` + 20 dp; Chat composer uses `imePadding()`; no fixed 1080p coordinates in UI.
- ColorOS: overlay window uses `FLAG_NOT_FOCUSABLE | FLAG_LAYOUT_IN_SCREEN` (as today), avoids covering status bar critical icons; don't request `SYSTEM_ALERT_WINDOW` during first launch — ask contextually when enabling the orb.
- Performance: orb Canvas redraw only while state ≠ IDLE; IDLE pulse uses a 4 s animator with `invalidate` throttled (or static ring if battery saver on); lists use `LazyColumn` keys.

---

## 10. Implementation handoff (file-level targets)

| Target path | Purpose | Replaces / derives from |
| --- | --- | --- |
| `ui/theme/Theme.kt` | `ReetuColors`, `ReetuTheme`, typography scale | `ReetTheme` |
| `ui/theme/Tokens.kt` (NEW) | Spacing, radii, motion constants | — |
| `ui/components/*` | `TopBar`, `SettingRow`, `StatusPill`, `MicButton`, `QuickChip`, `ConfirmSheet`, `ReetuMark`, `EmptyState`, `Banner`, `TypingDots` | `Components.kt` |
| `ui/hud/VoiceHudScreen.kt` + `ReetuOrb.kt` + `StateLabel.kt` | Home HUD and orb state machine rendering | `VoiceModeScreen.kt`, `VoiceModeScreen.Waveform` |
| `ui/hud/OrbState.kt` (NEW) | Shared enum `Idle, Listening, Thinking, Acting, Speaking` + reducer | — |
| `ui/chat/ChatScreen.kt`, `MessageRow.kt`, `Composer.kt`, `ActionStepCard.kt`, `ActionTimeline.kt` | Chat redesign + inline actions | existing chat files |
| `ui/permissions/PermissionsScreen.kt`, `PermissionRow.kt`, `GrantAllSheet.kt` | Permissions Center | `SpecialFeaturesPage.PermissionsTab` |
| `ui/settings/SettingsScreen.kt`, `ProvidersScreen.kt`, `VoiceSettingsScreen.kt`, `PersonaAgentScreen.kt` | Restructured Settings | existing settings pages |
| `ui/memory/MemoryScreen.kt` | Memory management | `SpecialFeaturesPage.ReetPersonaAndCloudTab` |
| `ui/about/AboutScreen.kt` | About | `SettingsScreen.AboutPage` |
| `phone/ReetuVoiceService.kt`, `ReetuOrbOverlayView.kt` | FGS + overlay orb | `ReetFloatingPetService.kt` |

**Visual acceptance checklist:** (1) HUD has one orb, one state line, chips, pill; no other clutter at 360 dp. (2) All five orb states visibly distinct and drive from the shared `OrbState`. (3) Chat shows user bubble + bubble-less assistant text + at least one `ActionStepCard` with ✓/!/✕. (4) Permissions rows flip status live after returning from system settings; Grant all never fakes a grant. (5) No legacy `#2563EB` blue, gradient `R` logo, cat pet, emoji menu, or six-accent picker anywhere. (6) Every color/space/radius in new code references tokens, not literals. (7) Reduce-motion renders IDLE static and transitions instantly. (8) TalkBack reads orb state and all step card outcomes.

