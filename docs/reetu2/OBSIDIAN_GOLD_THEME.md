# Reetu2.0 — Obsidian Gold Theme Notes

## Direction
- **Monochrome chrome on pure AMOLED black:** `#000000` canvas, white primary accent, neutral grey surfaces (`#0A0A0A` → `#1C1C1C`), hairlines `#2A2A2A`.
- **Single energy source:** the Home HUD hero core and floating orb are a molten gold/amber **real-time 3D nano-particle energy core** — an organic, asymmetric living galaxy of thousands of particles, glowing interconnections, flowing filaments and holographic shards with no fixed circle, sphere, ring or perfect orbit. Gold is reserved for the energy core, active HUD states, and the brand mark; primary buttons stay white-on-black (`accent = #FFFFFF`, `accentInk = #000000`).
- **Semantic mapping:** `success` is soft white (`#F2F2F2`), `warning` shares energy gold (`#FFC83D`), `danger` stays coral (`#FF5A52`), mapped into Material 3 `darkColorScheme` (`errorContainer` = 14% danger on black).
- **Brand assets:** `ReetuMark` draws the golden-core ring mark in Compose; `ic_launcher_foreground.xml` / `ic_launcher_monochrome.xml` / `ic_stat_reet.xml` are vector golden-galaxy marks on `#000000` adaptive-icon background (`colors.xml`, `themes.xml`). No text, logos, or watermarks inside the core.

## Energy Palette (`Tokens.kt` → `ReetuColors`)
| Token | Value | Role |
| --- | --- | --- |
| `energyCore` | `#FFF6D8` | white-hot nucleus, highlights, hottest particles |
| `energyGold` | `#FFC83D` | primary energy ramp, `Ai` wordmark accent, active HUD states |
| `energyAmber` | `#FF8A1E` | tendril arms, glowing links, halos |
| `energyEmber` | `#C2570A` | outer wisps, ember fragments, deep glow |
| `energyDeep` | `#3A1C03` | outer atmosphere falloff |

## Hero Core — Real-Time 3D Particle Core (OpenGL ES 3.0)
Implemented in `ui/hud/ParticleCoreGeometry.kt`, `CoreShaders.kt`, `CoreGlRenderer.kt`, `CoreTextureView.kt`, `CoreReactionModel.kt`, `ParticleCoreQuality.kt`, and `ReetuOrb.kt` (native Android OpenGL ES 3.0, no Three.js/WebView dependency):

1. **Organic asymmetric 3D geometry (`ParticleCoreGeometryFactory`):** 4,200 deterministic nano-particles generated from a fixed seed — 7 lumpy anisotropic cloud lobes, 5 uneven curved 3D tendril arms with different starts/lengths/wind directions/out-of-plane tilts, a dense white-hot core knot, sparse outer wisps biased toward the lobes, and bright hero shards, plus a low-frequency organic warp. No rings, orbits, perfect spheres, or circular symmetry are generated. Radii are bounded (`≤ 1.18`) while the cluster stays strongly asymmetric across octants (verified by JVM tests).
2. **Glowing interconnections:** each particle links to its nearest higher-index neighbour via a deterministic spatial hash (`linkEdgeCount` ~3.7k at full quality), stored sorted by the higher endpoint so adaptive quality can draw an exact prefix. 9 curved 3D energy filaments (22 segments each) carry travelling brightness pulses, and ~116 barycentric holographic shards drift and spin through the lobes.
3. **Shaders (`CoreShaders.kt`):** ten validated GLSL ES 3.00 programs. Vertex shaders share `coreDisplace` (breathing scale, audio turbulence, mid-band drift) and a `coreRamp` heat palette (ember → amber → gold → cream); particles render as soft additive point sprites in three glyph kinds (soft orbs, diamonds, squares), links/filaments as flowing additive lines, shards as barycentric edge-lit triangles. `gl_PointSize` is clamped to the device's `GL_ALIASED_POINT_SIZE_RANGE` (max 38 px).
4. **Post-processing:** scene renders additively into an RGBA8 offscreen FBO at the adaptive render scale → bright-pass threshold → separable 9-tap Gaussian bloom ping-pong (1–2 iterations) → filmic exposure/tone-map composite to the screen at full resolution. Background stays pure `#000000` outside the core glow.
5. **360° 3D motion:** model rotation accumulates on all three axes (X/Y/Z) with perspective camera (`CAMERA_Z = 4.1`, `FOV_Y = 40°`), so every silhouette continuously turns and reshapes. Shader shimmer/twinkle/turbulence keeps the idle core alive without any fixed circular HUD frame.

### Live Audio Reactivity
- **Listening:** `SpeechInput` publishes normalized microphone RMS to `OrbAudioBus` (plus derived bass/mid/treble envelopes); the HUD also passes `rmsLevel` directly to the renderer.
- **Speaking:** `TtsPlayer` attaches an Android `Visualizer` to its `MediaPlayer` audio session and publishes real waveform RMS + FFT bands (`CoreAudioAnalysis`) to `OrbAudioBus`, cleaning up on pause/completion/error/shutdown. If the platform Visualizer is unavailable, the renderer uses a speech-cadence animation fallback (`syntheticSpeechBands`) — never presented as real audio data.
- **Envelopes (`CoreReactionModel`):** frame-rate-independent attack/release smoothing on amplitude, bass, mid, treble, energy, glow and rotation speed. IDLE keeps a gentle 360° rotation + shimmer; LISTENING/SPEAKING expand/contract, vibrate, pulse, glow and rotate faster with audio intensity; returning to IDLE decays smoothly with no jump, freeze, flicker, or reset.
- **Adaptive 60 FPS (`CoreQualityGovernor`):** measures smoothed frame pacing and steps HIGH → MEDIUM → LOW (particle fractions 1.00 / 0.78 / 0.58, render scales 0.86 / 0.72 / 0.60, bloom iterations 2 / 2 / 1; even LOW keeps >2,000 particles) when slow, and recovers after sustained fast frames with cooldowns.
- **Reduce motion / Battery Saver:** `LocalAnimationsEnabled = false` (app setting or system animator scale 0) or Battery Saver while IDLE switches the render thread to on-demand static frames and renders a deterministic still frame at `STATIC_TIME = 4.2f`; state changes still update the still frame and resume animation when active.
- **Compact instances:** `orbSize < 110.dp` (e.g. AboutScreen's 72dp ornament) uses `CompactParticleCore`, a Compose Canvas 3D-projected subset of the same shared geometry and reaction model, avoiding a second GL surface.

## Minimal Home HUD
- Pure black full-screen canvas (`ReetuColors.bg`) with navigation-bar inset padding.
- **Top-left:** `Reet Ai` wordmark — `Reet` in white, `Ai` in `energyGold`; tapping opens Chat.
- **Top-right:** single minimal Settings gear (`48dp` touch target).
- **Center:** one large real-time 3D particle core sized from `BoxWithConstraints` (`min(maxWidth - 32dp, maxHeight × 0.74)`, clamped 120–560dp); tapping it talks / stops listening / stops speaking / cancels thinking or acting.
- **Nothing else on the HUD:** no state label, transcript line, mic button, Open-chat button, quick chips, permission pill, cards or persistent banners. Errors, permission blockers and chat banners surface as transient system `Toast`s; haptic feedback is kept. The pending-action `ConfirmSheet` remains for T2 safety confirmations.
- **GL host & fallback (v2.0.30):** the HUD is composed directly from the root `Box` when on `Screen.HUD` (outside `AnimatedContent`/graphics layers). The core is rendered by `CoreTextureView` — a `TextureView` with a dedicated EGL14 OpenGL ES 3.0 render thread (`SurfaceTexture` window surface, ES3 RGBA8888 window config) — so it composites inside the normal view hierarchy and can never be hidden behind an opaque window or punched surface. `CoreGlRenderer` validates the first scene with `glReadPixels` and reports a healthy frame only when non-black pixels rendered; `ReetuOrb` composes either the GL `TextureView` or the 3D-projected `CompactParticleCore` Canvas fallback (never both) and drops the GL view if no healthy frame arrives within 2 seconds.
- Removed obsolete 2D renderers/components: `GalaxyCoreRenderer.kt`, `StateLabel.kt`, `TranscriptLine.kt`.

## Floating Orb Overlay
- `phone/ReetuOrbOverlayView.kt` renders a compact 3D-projected subset (420 particles + glowing neighbour links) of the same organic geometry on a native `Canvas` (`drawPoints`/`drawLines` batched into heat/size buckets), with full X/Y/Z rotation and the shared `CoreReactionModel` + live `OrbAudioBus` snapshot. No rings, arcs, ticks, circles or orbital frames — only a soft translucent dark radial halo for legibility over other apps.
- `ValueAnimator` frame clock respects system animator scale, stops in `onDestroy`/`onDetachedFromWindow`, and keeps the existing `setOrbState` / `stopAnimations` service contract.
- Floating menu (`ReetFloatingPetService.kt`): near-black card `#0A0A0A`, hairline `#2A2A2A`, rows — **Talk** (gold on `#2A2110`), **Open Reetu** (white on `#121212`), **Hide** (coral `#FF5A52`).

## Screen Integration
- Active HUD/overlay states still map through `reduceOrbState` (`IDLE / LISTENING / THINKING / ACTING / SPEAKING`) and `ReetuOrbStateBus`.
- Voice output no longer uses Android device `TextToSpeech`: `TtsPlayer` plays only online **Free Pro Female Voice** (six Edge neural female voices; default professional Swara at neutral 1.0× pitch) or optional ElevenLabs/Fish Audio, with honest synthesis errors.
- Everything else inherits tokens via `ReetuTheme` / `ReetuColors` (monochrome chrome, typography, spacing, motion unchanged), keeping all prior honesty/permission/voice/brain behavior intact.
