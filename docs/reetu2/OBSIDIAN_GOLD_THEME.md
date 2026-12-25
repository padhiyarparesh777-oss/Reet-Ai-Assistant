# Reetu2.0 — Obsidian Gold Theme Notes

## Direction
- **Monochrome chrome on pure AMOLED black:** `#000000` canvas, white primary accent, neutral grey surfaces (`#0A0A0A` → `#1C1C1C`), hairlines `#2A2A2A`.
- **Single energy source:** the Home HUD hero core and floating orb are a molten gold/amber "unbalanced galaxy" radio-frequency hologram. Gold is reserved for the energy core, active HUD states, and the brand mark; primary buttons stay white-on-black (`accent = #FFFFFF`, `accentInk = #000000`).
- **Semantic mapping:** `success` is soft white (`#F2F2F2`), `warning` shares energy gold (`#FFC83D`), `danger` stays coral (`#FF5A52`), mapped into Material 3 `darkColorScheme` (`errorContainer` = 14% danger on black).
- **Brand assets:** `ReetuMark` draws the golden-core ring mark in Compose; `ic_launcher_foreground.xml` / `ic_launcher_monochrome.xml` / `ic_stat_reet.xml` are vector golden-galaxy marks on `#000000` adaptive-icon background (`colors.xml`, `themes.xml`). No text, logos, or watermarks inside the core.

## Energy Palette (`Tokens.kt` → `ReetuColors`)
| Token | Value | Role |
| --- | --- | --- |
| `energyCore` | `#FFF6D8` | white-hot nucleus, highlights, scan-line core |
| `energyGold` | `#FFC83D` | primary galaxy energy, HUD rings, active state label |
| `energyAmber` | `#FF8A1E` | spiral arms, RF waveform rings, halos |
| `energyEmber` | `#C2570A` | outer arm tips, ember fragments, deep glow |
| `energyDeep` | `#3A1C03` | outer atmosphere falloff |

## Hero Core — Procedural Compose Canvas
Implemented in `ui/hud/GalaxyCoreRenderer.kt` + `ui/hud/ReetuOrb.kt` (no bitmap assets, no GPU-only shaders):

1. **Backdrop:** radial amber-to-transparent halo over `#000000` (plus a faint gold atmosphere behind the HUD in `VoiceHudScreen`).
2. **Unbalanced spiral galaxy:** asymmetric 3-arm particle model (`armStarts = -0.55 / 1.05 / 2.65 rad`, differential rotation `ω = 0.62 / (0.42 + r)`), ~430 spiral particles + 104 dust motes batched into 10 `android.graphics.Paint` buckets using native `Canvas.drawPoints` (zero per-frame allocations), plus 22 twinkling hero stars.
3. **Nebula arms:** soft amber/gold arcs trailing the spiral with per-radius angular speed.
4. **Radio-frequency carrier rings:** two closed sinusoidal waveform paths (`7θ`, `11θ`, `3θ` harmonics) around the nucleus whose amplitude responds to `OrbState` and mic RMS; plus expanding ripple rings.
5. **Holographic HUD:** outer ring with rotating bracket arcs, rotating 3-segment gold ring with node dots, inner/outer scan sweep trail with a white-hot lead dot, counter-rotating 60-tick mechanical ring, dashed amber ring, and 4 circuit-trace paths with nodes.
6. **Floating digital fragments:** 9 orbiting/self-spinning geometric glyphs (squares, crosses, chips, chevrons) in gold/amber/white.
7. **Scan line:** vertical holographic sweep clipped to the inner sphere.
8. **Blazing nucleus:** 4-axis lens-flare rays, plasma radial glow, breathing orbital arcs, radial core bloom (white → `energyCore` → gold → amber → transparent) and white-hot center.

### Motion & Performance
- Single frame clock in `ReetuOrb` (`withFrameNanos`, clamped `dt ≤ 50 ms`) drives every layer; `clock` and `actingPop` are read inside the `Canvas` draw lambda so only the draw phase invalidates at 60 fps.
- State-reactive speed/energy: `IDLE 0.55×`, `LISTENING 1.15–1.6×` (RMS), `THINKING 1.9×`, `ACTING 1.65×` with 1.06 scale pop per `actingStepTick`, `SPEAKING 0.95–1.2×` with speech cadence.
- `LocalAnimationsEnabled = false` (app setting or system animator scale 0) and Battery Saver while `IDLE` freeze on a deterministic still frame (`STATIC_CLOCK = 4.2f`), preserving the same core art.
- Compact mode (`orbSize < 110.dp`, e.g. AboutScreen 72dp) halves particle counts and simplifies rings/Circuits automatically.
- `ReetuOrb` keeps its existing signature (`state`, `modifier`, `orbSize = 176.dp`, `rmsLevel`, `actingStepTick`, `onClick`), live-region semantics, power-save receiver, and 1.36× stage box for the HUD layout.

## Floating Orb Overlay
- `phone/ReetuOrbOverlayView.kt` mirrors the Obsidian Gold galaxy in native `android.graphics` (`RadialGradient` halo/glow/core, `LinearGradient` flare, 156 batched particles, hero stars, RF waveform rings, ripples, HUD rings/ticks/sweep, fragments, nucleus), on a translucent black backing disc for legibility over other apps.
- `ValueAnimator` frame clock respects system animator scale, adapts speed per `OrbState`, and stops in `onDestroy`/`onDetachedFromWindow`.
- Floating menu (`ReetFloatingPetService.kt`): near-black card `#0A0A0A`, hairline `#2A2A2A`, rows — **Talk** (gold on `#2A2110`), **Open Reetu** (white on `#121212`), **Hide** (coral `#FF5A52`).

## Screen Integration
- `StateLabel`: active states (`LISTENING` / `ACTING` / `SPEAKING`) now tint `energyGold`; `THINKING` white, `IDLE` secondary grey.
- `VoiceHudScreen`: faint radial amber atmosphere behind the stage on pure black. Minimal Home HUD (v2.0.26): removed quick-command chips (`Battery status`, `Open WhatsApp`, `Brightness 40%`, `Read screen`) and the bottom `PermissionHealthPill`; top bar now has only the golden `ReetuMark` leading and one `Settings` icon action. Orb, state label, transcript, contextual `Open chat` button, mic button, essential permission/mic banners, and the TTS confirmation sheet remain.
- Voice output (v2.0.26) no longer uses Android device `TextToSpeech`: `TtsPlayer` plays only online `Free Girl Voice` (Swara / Neerja Expressive / Neerja via Edge neural TTS) or optional ElevenLabs, with honest synthesis errors.
- Everything else inherits tokens via `ReetuTheme` / `ReetuColors` (monochrome chrome, typography, spacing, motion unchanged), keeping all prior honesty/permission/voice/brain behavior intact.
