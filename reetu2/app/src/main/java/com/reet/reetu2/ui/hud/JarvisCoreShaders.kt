package com.reet.reetu2.ui.hud

/**
 * GLSL ES 3.00 shaders for the REET AI JARVIS RF Particle Energy Core:
 * Glowing emerald-green heart, neon cyan particle trails, connected RF links,
 * irregular tilted 3D orbital rings, dynamic Thinking pattern harmonics,
 * and audio-reactive Speaking/Listening expansion on pure #000000 black.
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
uniform mat4 uViewProj;

vec3 jarvisDisplace(vec3 p, float kind) {
    float t = uTime;
    // Breathing + voice-synchronized rhythmic radial expansion
    float voicePulse = 0.145 * uBass + 0.085 * uAmp - 0.032 * uAmp * sin(t * 9.0);
    float breathe = 1.0 + 0.038 * sin(t * 0.95) + voicePulse;
    vec3 q = p * breathe;

    // Orbital trail particles swirl subtly along their tangent plane
    if (kind > 1.5) {
        float ang = t * (0.32 + 0.45 * uEnergy) + length(p.xy) * 0.6;
        float c = cos(ang * 0.18);
        float s = sin(ang * 0.18);
        q.xz = mat2(c, -s, s, c) * q.xz;
    }

    // RF turbulence + complex Thinking interference harmonics
    float rfAmp = 0.012 + 0.024 * uEnergy + 0.055 * uAmp + 0.038 * uMid + 0.060 * uPattern;
    q += rfAmp * vec3(
        sin(p.y * (4.6 + 2.4 * uPattern) + t * (1.4 + 1.8 * uPattern)) + 0.45 * cos(p.z * 7.2 - t * 1.3),
        sin(p.z * (4.9 + 2.2 * uPattern) + t * (1.2 + 1.6 * uPattern) + 1.5) + 0.45 * sin(p.x * 6.5 + t * 1.7),
        cos(p.x * (4.4 + 2.5 * uPattern) - t * (1.1 + 1.5 * uPattern) + 2.7) + 0.45 * sin(p.y * 6.9 - t * 1.4)
    );
    return q;
}
"""

    private const val COLOR_RAMP_GLSL = """
vec3 jarvisRamp(float h, float pattern, float alertTint, float scanPulse) {
    vec3 deepCyan = vec3(0.00, 0.46, 0.64);
    vec3 neonCyan = vec3(0.00, 0.92, 1.00);
    vec3 emerald  = vec3(0.00, 1.00, 0.56);
    vec3 mintCore = vec3(0.84, 1.00, 0.93);
    vec3 c = mix(deepCyan, neonCyan, smoothstep(0.0, 0.34, h));
    c = mix(c, emerald, smoothstep(0.32, 0.74, h));
    c = mix(c, mintCore, smoothstep(0.72, 1.0, h) * 0.88);
    // Subtle amber RF resonance during Thinking / Processing
    vec3 amber = vec3(1.00, 0.74, 0.16);
    c = mix(c, amber, clamp(pattern * 0.22 * (1.0 - h), 0.0, 0.25));
    c = mix(c, vec3(0.78, 1.00, 0.96), clamp(scanPulse * 0.28, 0.0, 0.32));
    c = mix(c, vec3(1.00, 0.32, 0.28), clamp(alertTint * 0.62, 0.0, 0.65));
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
    float twinkle = 0.72 + 0.28 * sin(uTime * (1.8 + aPhase * 1.4) + aPhase * 6.2831853);
    float pulse = 0.65 + 0.35 * sin(aPhase * 10.0 + uTime * 7.5);
    float size = aSize * uSizeBoost * (0.85 + 0.38 * uEnergy + 0.58 * uAmp * pulse);
    gl_PointSize = clamp(size * uPointScale * (4.1 / depth) * twinkle, 1.0, min(36.0, uMaxPointSize));
    vHeat = clamp(aHeat * (0.86 + 0.28 * uEnergy) + 0.14 * uBass, 0.0, 1.0);
    vPhase = aPhase;
    vKind = aKind;
    vAlpha = (0.58 + 0.42 * twinkle) * (0.82 + 0.38 * uEnergy + 0.34 * uAmp);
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
    vec3 col = jarvisRamp(vHeat, uPattern, uAlertTint, uScanPulse);
    float alpha;
    if (vKind < 0.5) {
        float glow = pow(core, 2.0);
        alpha = glow * (0.54 + 0.46 * core);
        col = mix(col, vec3(0.88, 1.0, 0.94), pow(core, 3.8) * (0.32 + 0.46 * vHeat));
    } else if (vKind < 1.5) {
        float d = abs(pc.x) + abs(pc.y);
        if (d > 0.94) discard;
        float dia = 1.0 - smoothstep(0.10, 0.94, d);
        alpha = dia * 0.94;
        col = mix(col, vec3(0.92, 1.0, 0.98), 0.34 + 0.52 * core);
    } else {
        float trail = pow(core, 1.7);
        alpha = trail * 0.86;
        col = mix(col, vec3(0.0, 0.96, 1.0), 0.35);
    }
    float shimmer = 0.82 + 0.18 * sin(uTime * 2.5 + vPhase * 3.0);
    alpha *= vAlpha * shimmer * (0.84 + 0.32 * uEnergy);
    fragColor = vec4(col * alpha, 1.0);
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
in float vHeat;
in float vPhase;
out vec4 fragColor;
""" + COLOR_RAMP_GLSL + """
void main() {
    float flow = 0.68 + 0.32 * sin(vPhase * 6.0 - uTime * (2.2 + 1.4 * uEnergy));
    float pulse = pow(clamp(0.5 + 0.5 * sin(vPhase * 6.2831853 - uTime * 2.8), 0.0, 1.0), 2.5);
    vec3 col = jarvisRamp(0.24 + 0.62 * vHeat, uPattern, uAlertTint, uScanPulse);
    float intensity = (0.36 + 0.40 * uEnergy + 0.32 * uAmp + 0.60 * pulse) * uLineAlpha * flow;
    fragColor = vec4(col * intensity, 1.0);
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
in vec3 vBary;
in float vHeat;
in float vPhase;
out vec4 fragColor;
""" + COLOR_RAMP_GLSL + """
void main() {
    float edge = min(vBary.x, min(vBary.y, vBary.z));
    float line = 1.0 - smoothstep(0.0, 0.10, edge);
    float shimmer = 0.58 + 0.42 * sin(uTime * 2.1 + vPhase * 3.0);
    vec3 col = jarvisRamp(vHeat, uPattern, uAlertTint, uScanPulse);
    float alpha = (0.14 + 0.86 * line) * shimmer * uShardAlpha * (0.65 + 0.55 * uEnergy + 0.40 * uAmp);
    fragColor = vec4(col * alpha, 1.0);
}
"""

    val COMPOSITE_FRAGMENT: String = VERSION + """
precision highp float;
uniform sampler2D uScene;
uniform sampler2D uBloom;
uniform float uExposure;
uniform float uEnergy;
uniform float uAmp;
uniform float uGlow;
uniform float uAlertTint;
uniform float uScanPulse;
in vec2 vUv;
out vec4 fragColor;
void main() {
    vec3 scene = texture(uScene, vUv).rgb;
    vec3 bloom = texture(uBloom, vUv).rgb;
    vec3 c = scene + bloom * (0.98 + 0.65 * uEnergy + 0.35 * uAmp);
    c *= uExposure * (0.84 + 0.28 * uGlow) * (1.0 + 0.30 * uEnergy);
    c = 1.0 - exp(-c * 1.28);
    c *= mix(vec3(0.95, 1.02, 1.04), vec3(1.08, 0.68, 0.62), clamp(uAlertTint * 0.55, 0.0, 0.55));
    c *= 1.0 + clamp(uScanPulse * 0.14, 0.0, 0.14);
    vec2 d = vUv - 0.5;
    float vig = 1.0 - 0.28 * smoothstep(0.32, 0.78, length(d));
    c *= vig;
    fragColor = vec4(max(c, vec3(0.0)), 1.0);
}
"""
}
