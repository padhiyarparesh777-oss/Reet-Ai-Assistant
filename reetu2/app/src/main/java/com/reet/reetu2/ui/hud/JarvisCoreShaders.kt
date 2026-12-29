package com.reet.reetu2.ui.hud

/**
 * GLSL ES 3.00 shaders for the upgraded Organic 3D Neural Particle Orbit Core:
 * - Transparent RGBA premultiplied compositing (zero opaque square background)
 * - Smooth `uThemeMix` morph between REET AI (0.0: Neon Pink + Magenta + Rose)
 *   and JARVIS AI (1.0: Sky Blue + Ice Sky + Pure Cobalt)
 * - Irregular multi-orbit 3D particle precession, connected synaptic filaments,
 *   soft volumetric center aura, and voice/state wave harmonics.
 */
internal object JarvisCoreShaders {

    private const val VERSION = "#version 300 es\n"

    private const val COMMON_VERTEX = """
precision highp float;
precision highp int;
uniform float uTime;
uniform float uEnergy;
uniform float uAmp;
uniform float uBass;
uniform float uMid;
uniform float uTreble;
uniform float uGlow;
uniform float uAlertTint;
uniform float uScanPulse;
uniform float uPattern;
uniform float uThemeMix;
uniform mat4 uViewProj;

vec3 jarvisDisplace(vec3 p, float kind) {
    float t = uTime;
    // Organic breathing + fluid voice-synchronized radial expansion
    float voicePulse = 0.145 * uBass + 0.088 * uAmp - 0.026 * uAmp * sin(t * 8.4);
    float breathe = 1.0 + 0.036 * sin(t * 0.92 + p.x * 1.4) + voicePulse;
    vec3 q = p * breathe;

    // Orbital stream particles precess differentially in 3D space
    if (kind > 1.5) {
        float ang = t * (0.28 + 0.42 * uEnergy) + length(p.xy) * 0.72;
        float c = cos(ang * 0.19);
        float s = sin(ang * 0.19);
        q.xz = mat2(c, -s, s, c) * q.xz;
        float tiltAng = sin(t * 0.35) * (0.06 + 0.08 * uPattern);
        float ct = cos(tiltAng);
        float st = sin(tiltAng);
        q.yz = mat2(ct, -st, st, ct) * q.yz;
    }

    // Neural RF turbulence + intelligent harmonic traveling waves during Thinking/Processing
    float rfAmp = 0.014 + 0.026 * uEnergy + 0.058 * uAmp + 0.040 * uMid + 0.065 * uPattern;
    q += rfAmp * vec3(
        sin(p.y * (4.4 + 2.6 * uPattern) + t * (1.35 + 1.85 * uPattern)) + 0.48 * cos(p.z * 7.0 - t * 1.25),
        sin(p.z * (4.8 + 2.3 * uPattern) + t * (1.18 + 1.65 * uPattern) + 1.6) + 0.48 * sin(p.x * 6.4 + t * 1.62),
        cos(p.x * (4.3 + 2.4 * uPattern) - t * (1.08 + 1.55 * uPattern) + 2.8) + 0.48 * sin(p.y * 6.8 - t * 1.38)
    );
    return q;
}
"""

    private const val COLOR_RAMP_GLSL = """
vec3 neuralRamp(float h, float pattern, float alertTint, float scanPulse, float themeMix) {
    // REET AI (themeMix = 0.0): Wine Magenta -> Electric Magenta -> Neon Pink -> Rose Plasma Core
    vec3 reetDeep = vec3(0.46, 0.04, 0.38);
    vec3 reetMag  = vec3(0.88, 0.14, 0.85);
    vec3 reetPink = vec3(1.00, 0.18, 0.58);
    vec3 reetCore = vec3(1.00, 0.88, 0.96);
    vec3 reetCol = mix(reetDeep, reetMag, smoothstep(0.0, 0.34, h));
    reetCol = mix(reetCol, reetPink, smoothstep(0.32, 0.74, h));
    reetCol = mix(reetCol, reetCore, smoothstep(0.72, 1.0, h) * 0.92);

    // JARVIS AI (themeMix = 1.0): Deep Cerulean -> Electric Sky Blue -> Ice Sky -> Luminous Sky Core
    vec3 jDeep = vec3(0.03, 0.36, 0.72);
    vec3 jSky  = vec3(0.08, 0.65, 0.94);
    vec3 jIce  = vec3(0.42, 0.84, 1.00);
    vec3 jCore = vec3(0.90, 0.98, 1.00);
    vec3 jCol = mix(jDeep, jSky, smoothstep(0.0, 0.34, h));
    jCol = mix(jCol, jIce, smoothstep(0.32, 0.74, h));
    jCol = mix(jCol, jCore, smoothstep(0.72, 1.0, h) * 0.92);

    vec3 c = mix(reetCol, jCol, clamp(themeMix, 0.0, 1.0));
    vec3 waveHighlight = mix(vec3(0.98, 0.58, 1.00), vec3(1.00, 0.74, 0.18), clamp(themeMix, 0.0, 1.0));
    c = mix(c, waveHighlight, clamp(pattern * 0.24 * (1.0 - h * 0.35), 0.0, 0.26));
    c = mix(c, vec3(0.94, 0.97, 1.00), clamp(scanPulse * 0.26, 0.0, 0.28));
    c = mix(c, vec3(1.00, 0.28, 0.32), clamp(alertTint * 0.62, 0.0, 0.65));
    return c;
}
"""

    val PARTICLE_VERTEX: String = VERSION + COMMON_VERTEX + """
layout(location = 0) in vec3 aPos;
layout(location = 1) in float aSize;
layout(location = 2) in float aPhase;
layout(location = 3) in float aHeat;
layout(location = 4) in float aKind;
uniform float uPointScale;
uniform float uSizeBoost;
uniform float uMaxPointSize;
out float vHeat;
out float vPhase;
out float vKind;
out float vAlpha;
void main() {
    vec3 p = jarvisDisplace(aPos, aKind);
    vec4 clip = uViewProj * vec4(p, 1.0);
    gl_Position = clip;
    float depth = max(0.65, clip.w);
    float twinkle = 0.72 + 0.28 * sin(uTime * (1.7 + aPhase * 1.5) + aPhase * 6.2831853);
    float pulse = 0.65 + 0.35 * sin(aPhase * 10.0 + uTime * 7.2);
    float size = aSize * uSizeBoost * (0.85 + 0.36 * uEnergy + 0.56 * uAmp * pulse);
    gl_PointSize = clamp(size * uPointScale * (4.1 / depth) * twinkle, 1.0, min(36.0, uMaxPointSize));
    vHeat = clamp(aHeat * (0.86 + 0.28 * uEnergy) + 0.14 * uBass, 0.0, 1.0);
    vPhase = aPhase;
    vKind = aKind;
    vAlpha = (0.58 + 0.42 * twinkle) * (0.82 + 0.36 * uEnergy + 0.34 * uAmp);
}
"""

    val PARTICLE_FRAGMENT: String = VERSION + """
precision highp float;
precision highp int;
uniform float uTime;
uniform float uEnergy;
uniform float uAmp;
uniform float uAlertTint;
uniform float uScanPulse;
uniform float uPattern;
uniform float uThemeMix;
in float vHeat;
in float vPhase;
in float vKind;
in float vAlpha;
out vec4 fragColor;
""" + COLOR_RAMP_GLSL + """
void main() {
    vec2 pc = gl_PointCoord * 2.0 - 1.0;
    float r = length(pc);
    if (r > 1.0) discard;
    float core = 1.0 - smoothstep(0.0, 1.0, r);
    vec3 col = neuralRamp(vHeat, uPattern, uAlertTint, uScanPulse, uThemeMix);
    vec3 hotCore = mix(vec3(1.0, 0.90, 0.97), vec3(0.89, 0.97, 1.00), clamp(uThemeMix, 0.0, 1.0));
    float alpha;
    if (vKind < 0.5) {
        float glow = pow(core, 2.05);
        alpha = glow * (0.54 + 0.46 * core);
        col = mix(col, hotCore, pow(core, 3.8) * (0.34 + 0.46 * vHeat));
    } else if (vKind < 1.5) {
        float d = abs(pc.x) + abs(pc.y);
        if (d > 0.94) discard;
        float dia = 1.0 - smoothstep(0.10, 0.94, d);
        alpha = dia * 0.94;
        col = mix(col, hotCore, 0.32 + 0.52 * core);
    } else {
        float trail = pow(core, 1.72);
        alpha = trail * 0.88;
        vec3 outerEdge = mix(vec3(0.96, 0.32, 0.90), vec3(0.22, 0.76, 1.00), clamp(uThemeMix, 0.0, 1.0));
        col = mix(col, outerEdge, 0.32);
    }
    float shimmer = 0.82 + 0.18 * sin(uTime * 2.5 + vPhase * 3.0);
    alpha *= vAlpha * shimmer * (0.84 + 0.32 * uEnergy);
    fragColor = vec4(col * alpha, alpha);
}
"""

    val LINE_VERTEX: String = VERSION + COMMON_VERTEX + """
layout(location = 0) in vec3 aPos;
layout(location = 1) in float aPhase;
layout(location = 2) in float aHeat;
out float vHeat;
out float vPhase;
void main() {
    vec3 p = jarvisDisplace(aPos, 2.0);
    gl_Position = uViewProj * vec4(p, 1.0);
    vHeat = aHeat;
    vPhase = aPhase;
}
"""

    val LINE_FRAGMENT: String = VERSION + """
precision highp float;
precision highp int;
uniform float uTime;
uniform float uEnergy;
uniform float uAmp;
uniform float uLineAlpha;
uniform float uAlertTint;
uniform float uScanPulse;
uniform float uPattern;
uniform float uThemeMix;
in float vHeat;
in float vPhase;
out vec4 fragColor;
""" + COLOR_RAMP_GLSL + """
void main() {
    float waveSpeed = 2.1 + 1.5 * uEnergy + 2.2 * uPattern;
    float flow = 0.64 + 0.36 * sin(vPhase * 6.0 - uTime * waveSpeed);
    float pulse = pow(clamp(0.5 + 0.5 * sin(vPhase * 6.2831853 - uTime * (waveSpeed * 1.2)), 0.0, 1.0), 2.4);
    vec3 col = neuralRamp(0.22 + 0.64 * vHeat, uPattern, uAlertTint, uScanPulse, uThemeMix);
    float intensity = (0.34 + 0.38 * uEnergy + 0.34 * uAmp + 0.62 * pulse) * uLineAlpha * flow;
    fragColor = vec4(col * intensity, intensity);
}
"""

    val SHARD_VERTEX: String = VERSION + COMMON_VERTEX + """
layout(location = 0) in vec3 aCenter;
layout(location = 1) in vec3 aCorner;
layout(location = 2) in vec3 aBary;
layout(location = 3) in float aPhase;
layout(location = 4) in float aHeat;
out vec3 vBary;
out float vHeat;
out float vPhase;
void main() {
    vec3 c = jarvisDisplace(aCenter, 2.0);
    float ang = uTime * (0.45 + 0.60 * fract(aPhase * 0.1591549)) + aPhase;
    float cs = cos(ang);
    float sn = sin(ang);
    vec3 off = aCorner;
    off.xy = mat2(cs, -sn, sn, cs) * off.xy;
    float ang2 = ang * 0.78;
    off.xz = mat2(cos(ang2), -sin(ang2), sin(ang2), cos(ang2)) * off.xz;
    off *= 1.0 + 0.24 * uEnergy + 0.36 * uAmp + 0.24 * uBass;
    gl_Position = uViewProj * vec4(c + off, 1.0);
    vBary = aBary;
    vHeat = aHeat;
    vPhase = aPhase;
}
"""

    val SHARD_FRAGMENT: String = VERSION + """
precision highp float;
precision highp int;
uniform float uTime;
uniform float uEnergy;
uniform float uAmp;
uniform float uShardAlpha;
uniform float uAlertTint;
uniform float uScanPulse;
uniform float uPattern;
uniform float uThemeMix;
in vec3 vBary;
in float vHeat;
in float vPhase;
out vec4 fragColor;
""" + COLOR_RAMP_GLSL + """
void main() {
    float edge = min(vBary.x, min(vBary.y, vBary.z));
    float line = 1.0 - smoothstep(0.0, 0.10, edge);
    float shimmer = 0.58 + 0.42 * sin(uTime * 2.1 + vPhase * 3.0);
    vec3 col = neuralRamp(vHeat, uPattern, uAlertTint, uScanPulse, uThemeMix);
    float alpha = (0.14 + 0.86 * line) * shimmer * uShardAlpha * (0.65 + 0.55 * uEnergy + 0.40 * uAmp);
    fragColor = vec4(col * alpha, alpha);
}
"""

    val COMPOSITE_FRAGMENT: String = VERSION + """
precision highp float;
uniform sampler2D uScene;
uniform sampler2D uBloom;
uniform float uExposure;
uniform float uEnergy;
uniform float uAmp;
uniform float uBass;
uniform float uGlow;
uniform float uAlertTint;
uniform float uScanPulse;
uniform float uThemeMix;
in vec2 vUv;
out vec4 fragColor;
void main() {
    vec2 centered = vUv - 0.5;
    float dist = length(centered);

    // Soft volumetric central energy aura (zero geometric edge or solid box)
    float k = 28.0 - 7.5 * clamp(uEnergy + uBass * 0.65, 0.0, 1.45);
    float halo = exp(-dist * dist * k) * (0.16 + 0.14 * uEnergy + 0.22 * uBass + 0.08 * uGlow);
    vec3 reetHalo = vec3(1.00, 0.22, 0.68);
    vec3 jarvisHalo = vec3(0.22, 0.74, 0.98);
    vec3 coreHalo = mix(reetHalo, jarvisHalo, clamp(uThemeMix, 0.0, 1.0)) * halo;

    vec3 scene = texture(uScene, vUv).rgb;
    vec3 bloom = texture(uBloom, vUv).rgb;
    vec3 c = scene + bloom * (1.02 + 0.62 * uEnergy + 0.34 * uAmp) + coreHalo;
    c *= uExposure * (0.85 + 0.26 * uGlow) * (1.0 + 0.28 * uEnergy);
    c = 1.0 - exp(-c * 1.28);

    vec3 tintReet = vec3(1.04, 0.92, 1.02);
    vec3 tintJarvis = vec3(0.94, 1.02, 1.04);
    vec3 baseTint = mix(tintReet, tintJarvis, clamp(uThemeMix, 0.0, 1.0));
    c *= mix(baseTint, vec3(1.08, 0.64, 0.60), clamp(uAlertTint * 0.55, 0.0, 0.55));
    c *= 1.0 + clamp(uScanPulse * 0.14, 0.0, 0.14);

    // Smooth radial border falloff to exact 0.0 so the TextureView never shows square edges
    float edgeFade = 1.0 - smoothstep(0.64, 0.98, dist * 2.0);
    c = max(c, vec3(0.0)) * edgeFade;
    float peak = max(c.r, max(c.g, c.b));
    float luma = dot(c, vec3(0.299, 0.587, 0.114));
    float alpha = clamp(peak * 1.42 + luma * 0.22, 0.0, 1.0) * edgeFade;
    if (alpha < 0.003) {
        fragColor = vec4(0.0);
    } else {
        fragColor = vec4(min(c, vec3(alpha)), alpha);
    }
}
"""
}
