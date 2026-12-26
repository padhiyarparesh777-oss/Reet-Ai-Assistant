package com.reet.reetu2.ui.hud

/**
 * GLSL ES 3.00 shader sources for the real-time 3D golden particle core.
 *
 * Pipeline: additive scene pass (particles, glowing links, energy filaments,
 * holographic shards) into an RGBA8 FBO, bright-pass extraction, separable
 * Gaussian bloom blur, then a filmic composite to the screen. The background
 * clears to pure black and stays pure black everywhere outside the core glow.
 */
internal object CoreShaders {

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
uniform mat4 uViewProj;

vec3 coreRamp(float h) {
    vec3 deep = vec3(0.227, 0.109, 0.012);
    vec3 ember = vec3(0.761, 0.341, 0.039);
    vec3 amber = vec3(1.0, 0.541, 0.118);
    vec3 gold = vec3(1.0, 0.784, 0.239);
    vec3 cream = vec3(1.0, 0.965, 0.847);
    vec3 c = mix(ember, amber, smoothstep(0.0, 0.32, h));
    c = mix(c, gold, smoothstep(0.28, 0.72, h));
    c = mix(c, cream, smoothstep(0.70, 1.0, h) * 0.82);
    return mix(deep, c, smoothstep(0.0, 0.18, h) * 0.85 + 0.15);
}

vec3 coreDisplace(vec3 p) {
    float t = uTime;
    float breathe = 1.0
        + 0.044 * sin(t * 0.82)
        + 0.125 * uBass + 0.060 * uAmp
        - 0.040 * uAmp * sin(t * 8.3);
    vec3 q = p * breathe;
    float turb = 0.014 + 0.026 * uEnergy + 0.060 * uAmp + 0.040 * uBass + 0.015 * uMid;
    q += turb * vec3(
        sin(p.y * 4.3 + t * 1.25) + 0.45 * sin(p.z * 7.1 - t * 0.9),
        sin(p.z * 4.8 + t * 1.05 + 1.7) + 0.45 * sin(p.x * 6.4 + t * 1.4),
        sin(p.x * 4.1 + t * 0.95 + 3.1) + 0.45 * sin(p.y * 6.8 - t * 1.1)
    );
    q += (0.030 * sin(t * 0.63) + 0.050 * uMid) * vec3(
        sin(p.z * 2.1 + 0.4),
        sin(p.x * 2.3 + 1.3),
        sin(p.y * 2.0 + 2.1)
    );
    return q;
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
    vec3 p = coreDisplace(aPos);
    vec4 clip = uViewProj * vec4(p, 1.0);
    gl_Position = clip;
    float depth = max(0.65, clip.w);
    float twinkle = 0.72 + 0.28 * sin(uTime * (1.4 + aPhase * 0.9) + aPhase * 6.2831853);
    float pulse = 0.65 + 0.35 * sin(aPhase * 9.0 + uTime * 7.0);
    float size = aSize * uSizeBoost * (0.86 + 0.34 * uEnergy + 0.55 * uAmp * pulse);
    gl_PointSize = clamp(size * uPointScale * (4.1 / depth) * twinkle, 1.0, min(38.0, uMaxPointSize));
    vHeat = clamp(aHeat * (0.82 + 0.30 * uEnergy) + 0.14 * uBass, 0.0, 1.0);
    vPhase = aPhase;
    vKind = aKind;
    vAlpha = (0.55 + 0.45 * twinkle) * (0.82 + 0.36 * uEnergy + 0.30 * uAmp);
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
in float vHeat;
in float vPhase;
in float vKind;
in float vAlpha;
out vec4 fragColor;

vec3 particleRamp(float h) {
    vec3 ember = vec3(0.761, 0.341, 0.039);
    vec3 amber = vec3(1.0, 0.541, 0.118);
    vec3 gold = vec3(1.0, 0.784, 0.239);
    vec3 cream = vec3(1.0, 0.965, 0.847);
    vec3 c = mix(ember, amber, smoothstep(0.0, 0.35, h));
    c = mix(c, gold, smoothstep(0.30, 0.72, h));
    c = mix(c, cream, smoothstep(0.68, 1.0, h) * 0.86);
    return c;
}

void main() {
    vec2 pc = gl_PointCoord * 2.0 - 1.0;
    float r = length(pc);
    if (r > 1.0) discard;
    float core = 1.0 - smoothstep(0.0, 1.0, r);
    vec3 col = particleRamp(vHeat);
    float alpha;
    if (vKind < 0.5) {
        float glow = pow(core, 2.1);
        alpha = glow * (0.52 + 0.48 * core);
        col = mix(col, vec3(1.0, 0.98, 0.9), pow(core, 4.0) * (0.30 + 0.45 * vHeat));
    } else if (vKind < 1.5) {
        float d = abs(pc.x) + abs(pc.y);
        if (d > 0.94) discard;
        float dia = 1.0 - smoothstep(0.10, 0.94, d);
        alpha = dia * 0.92;
        col = mix(col, vec3(1.0, 0.98, 0.9), 0.32 + 0.55 * core);
    } else {
        vec2 q = abs(pc);
        float box = max(q.x, q.y);
        if (box > 0.86) discard;
        float edge = 1.0 - smoothstep(0.52, 0.86, box);
        alpha = (0.18 + 0.82 * edge) * 0.82;
        col = mix(col, vec3(1.0, 0.95, 0.8), 0.25);
    }
    float shimmer = 0.82 + 0.18 * sin(uTime * 2.1 + vPhase * 2.0);
    col = mix(col, vec3(1.0, 0.96, 0.82), clamp(uScanPulse * 0.28, 0.0, 0.35));
    col = mix(col, vec3(1.0, 0.33, 0.24), clamp(uAlertTint * 0.58, 0.0, 0.60));
    alpha *= vAlpha * shimmer * (0.82 + 0.30 * uEnergy);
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
    vec3 p = coreDisplace(aPos);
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
in float vHeat;
in float vPhase;
out vec4 fragColor;

vec3 lineRamp(float h) {
    vec3 ember = vec3(0.761, 0.341, 0.039);
    vec3 amber = vec3(1.0, 0.541, 0.118);
    vec3 gold = vec3(1.0, 0.784, 0.239);
    vec3 cream = vec3(1.0, 0.965, 0.847);
    vec3 c = mix(ember, amber, smoothstep(0.0, 0.35, h));
    c = mix(c, gold, smoothstep(0.30, 0.72, h));
    c = mix(c, cream, smoothstep(0.68, 1.0, h) * 0.82);
    return c;
}

void main() {
    float flow = 0.70 + 0.30 * sin(vPhase * 5.0 - uTime * (1.8 + 1.2 * uEnergy));
    float pulse = pow(clamp(0.5 + 0.5 * sin(vPhase * 5.0 - uTime * 2.6), 0.0, 1.0), 3.0);
    vec3 col = lineRamp(0.30 + 0.62 * vHeat);
    float intensity = (0.34 + 0.36 * uEnergy + 0.30 * uAmp + 0.65 * pulse) * uLineAlpha * flow;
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
    vec3 c = coreDisplace(aCenter);
    float ang = uTime * (0.35 + 0.55 * fract(aPhase * 0.1591549)) + aPhase;
    float cs = cos(ang);
    float sn = sin(ang);
    mat2 r2 = mat2(cs, -sn, sn, cs);
    vec3 off = aCorner;
    off.xy = r2 * off.xy;
    float ang2 = ang * 0.73;
    mat2 r3 = mat2(cos(ang2), -sin(ang2), sin(ang2), cos(ang2));
    off.xz = r3 * off.xz;
    off *= 1.0 + 0.22 * uEnergy + 0.35 * uAmp + 0.22 * uBass;
    vec3 p = c + off;
    gl_Position = uViewProj * vec4(p, 1.0);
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
in vec3 vBary;
in float vHeat;
in float vPhase;
out vec4 fragColor;

vec3 shardRamp(float h) {
    vec3 ember = vec3(0.761, 0.341, 0.039);
    vec3 amber = vec3(1.0, 0.541, 0.118);
    vec3 gold = vec3(1.0, 0.784, 0.239);
    vec3 cream = vec3(1.0, 0.965, 0.847);
    vec3 c = mix(ember, amber, smoothstep(0.0, 0.35, h));
    c = mix(c, gold, smoothstep(0.30, 0.72, h));
    c = mix(c, cream, smoothstep(0.68, 1.0, h) * 0.82);
    return c;
}

void main() {
    float edge = min(vBary.x, min(vBary.y, vBary.z));
    float line = 1.0 - smoothstep(0.0, 0.09, edge);
    float shimmer = 0.55 + 0.45 * sin(uTime * 1.8 + vPhase * 3.0);
    float fill = 0.06 + 0.10 * shimmer;
    float a = (fill + line * (0.55 + 0.35 * shimmer)) * uShardAlpha *
        (0.55 + 0.45 * uEnergy + 0.35 * uAmp);
    vec3 col = mix(shardRamp(0.50 + 0.50 * vHeat), vec3(1.0, 0.98, 0.9), line * 0.35);
    fragColor = vec4(col * a, 1.0);
}
"""

    val FULLSCREEN_VERTEX: String = VERSION + """
out vec2 vUv;
void main() {
    vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
    vUv = p;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
"""

    val BRIGHT_FRAGMENT: String = VERSION + """
precision highp float;
uniform sampler2D uScene;
uniform float uThreshold;
in vec2 vUv;
out vec4 fragColor;
void main() {
    vec3 c = texture(uScene, vUv).rgb;
    float luma = dot(c, vec3(0.299, 0.587, 0.114));
    float w = smoothstep(uThreshold, uThreshold + 0.45, luma);
    fragColor = vec4(c * w, 1.0);
}
"""

    val BLUR_FRAGMENT: String = VERSION + """
precision highp float;
uniform sampler2D uTex;
uniform vec2 uTexel;
in vec2 vUv;
out vec4 fragColor;
void main() {
    vec3 sum = vec3(0.0);
    float wsum = 0.0;
    for (int i = -4; i <= 4; i++) {
        float fi = float(i);
        float w = exp(-fi * fi * 0.16);
        sum += texture(uTex, vUv + uTexel * fi).rgb * w;
        wsum += w;
    }
    fragColor = vec4(sum / wsum, 1.0);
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
    vec3 c = scene + bloom * (0.95 + 0.65 * uEnergy + 0.35 * uAmp);
    c *= uExposure * (0.82 + 0.28 * uGlow) * (1.0 + 0.32 * uEnergy);
    c = 1.0 - exp(-c * 1.25);
    c *= mix(vec3(1.03, 1.0, 0.94), vec3(1.08, 0.72, 0.62), clamp(uAlertTint * 0.55, 0.0, 0.55));
    c *= 1.0 + clamp(uScanPulse * 0.14, 0.0, 0.14);
    vec2 d = vUv - 0.5;
    float vig = 1.0 - 0.30 * smoothstep(0.30, 0.78, length(d));
    c *= vig;
    fragColor = vec4(max(c, vec3(0.0)), 1.0);
}
"""
}
