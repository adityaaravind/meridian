// Meridian's live colour, for iPhone. The same two shaders as on Android
// (android/app/src/main/assets/aura/aura.sksl and flow.sksl), written for Metal.
// The colour rule of the flow follows ShaderGradient's waterPlane, MIT, github.com/ruucm/shadergradient.
#include <metal_stdlib>
#include <SwiftUI/SwiftUI_Metal.h>
using namespace metal;

namespace {

float hash(float2 p) {
    float3 q = fract(float3(p.x, p.y, p.x) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noiseA(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), f.x),
               mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x), f.y);
}

float noiseF(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), f.x),
               mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x), f.y) * 2.0 - 1.0;
}

float sheet(float2 p, float t) {
    float a = noiseF(p * 0.9 + float2(t * 0.16, -t * 0.11));
    return a + 0.45 * noiseF(p * 1.7 + a * 0.6 + float2(-t * 0.13, t * 0.17) + 11.0);
}

// Light falls off fast at the edge and then trails, like a blurred layer in the references.
float side(float d, float inset, float blur) {
    float x = max((d - inset) / blur + 0.35, 0.0);
    return 1.0 - exp(-pow(x, 1.6));
}

} // namespace

[[ stitchable ]] half4 meridianAura(float2 frag, half4 under, float2 size, float3 clock, float4 shape, float2 look, float4 inset,
                                    float3 core, float3 deep, float3 mid, float3 rimA, float3 rimB, float3 blob, float4 blobAt) {
    float m = min(size.x, size.y);
    float2 uv = frag / size;
    float2 pm = frag / m;

    // Slow two-octave drift. It bends the field, so light crawls along the rim.
    float t = clock.x * 2.8;
    float2 w = float2(0.0);
    if (shape.z > 0.0) {
        w = float2(
            noiseA(pm * 1.7 + float2(t * 0.21, -t * 0.13)) + 0.5 * noiseA(pm * 3.1 + float2(-t * 0.17, t * 0.23) + 9.0),
            noiseA(pm * 1.7 + float2(-t * 0.16, t * 0.19) + 21.0) + 0.5 * noiseA(pm * 3.1 + float2(t * 0.14, t * 0.2) + 37.0)
        ) - 0.75;
    }
    // The core sits behind the rim, so it moves against the tilt. That is the depth cue.
    // The core also circles slowly, so the bright side visibly travels around the card.
    float2 orbit = float2(cos(t * 0.42), sin(t * 0.33)) * 0.85;
    float2 q = pm + (w * 1.7 + orbit) * shape.z - clock.yz * 0.05;
    float2 s = size / m;

    float swell = 0.034 * sin(t * 0.5) * step(0.0001, shape.z);
    float4 ins = inset + swell;
    float dark = side(q.x, ins.x, shape.y) * side(q.y, ins.y, shape.y)
               * side(s.x - q.x, ins.z, shape.y) * side(s.y - q.y, ins.w, shape.y);
    float f = 1.0 - dark;

    float hue = clamp(noiseA(uv * 1.6 + float2(t * 0.17, -t * 0.14) + 4.0) * 1.9 - 0.45, 0.0, 1.0);
    float3 rim = mix(rimA, rimB, hue);
    float3 col = mix(core, deep, smoothstep(0.0, 0.42, f));
    col = mix(col, mid, smoothstep(0.28, 0.74, f));
    col = mix(col, rim, smoothstep(0.62, 1.0, f));

    float2 bc = blobAt.xy + (w.yx * 1.6 + orbit.yx) * shape.z - clock.yz * 0.03;
    float2 bd = (uv - bc) * s / max(blobAt.z, 0.001);
    col = mix(col, blob, exp(-dot(bd, bd) * 1.6) * blobAt.w);

    float2 h = size * 0.5;
    float2 c = frag - h;
    float2 k = abs(c) - h + shape.x;
    float2 kp = max(k, 0.0);
    float len = pow(pow(kp.x, 2.6) + pow(kp.y, 2.6), 1.0 / 2.6);
    float d = min(max(k.x, k.y), 0.0) + len - shape.x;

    // Halo: the thin bright line of rim colour that follows the outline.
    col = mix(col, rim, shape.w * exp(d / (0.028 * m)));

    // Matte: static grain, also hides 8-bit banding in the dark ramps.
    float g = hash(floor(frag / max(1.0 * 0.5, 1.0)) + 0.5) - 0.5;
    col += g * (0.006 + look.y * dot(col, float3(0.3, 0.5, 0.2)));

    // Glass lip: a hairline lit from the top left, following the tilt.
    float2 n = (len > 0.001) ? normalize(kp * sign(c)) : (k.x > k.y ? float2(sign(c.x), 0.0) : float2(0.0, sign(c.y)));
    float2 l = normalize(float2(-0.55, -0.84) + clock.yz * 0.9);
    float lit = pow(max(dot(n, l), 0.0), 2.0) + 0.28 * pow(max(dot(n, -l), 0.0), 3.0);
    float lip = 1.0 - smoothstep(0.0, 1.0 * 1.3, abs(d + 1.0 * 0.7));
    col += lip * (0.12 + lit) * look.x;

    return half4(half3(clamp(col, 0.0, 1.0)), 1.0h);
}

[[ stitchable ]] half4 meridianFlow(float2 frag, half4 under, float2 size, float3 clock, float3 a, float3 b, float3 c, float3 base, float4 orb, float2 fade) {
    float m = min(size.x, size.y);
    float2 uv = frag / size;
    float2 p = (frag - size * 0.5) / m * 2.0 - clock.yz * 0.12;
    float t = clock.x * 2.6;
    // The whole sheet swings and turns, so colour travels across the screen instead of simmering in place.
    p += float2(sin(t * 0.21), cos(t * 0.17)) * 0.45;
    float turn = 0.5 * sin(t * 0.09);
    p = float2(p.x * cos(turn) - p.y * sin(turn), p.x * sin(turn) + p.y * cos(turn));
    float h = sheet(p, t);
    float e = 0.04;
    float3 n = normalize(float3(h - sheet(p + float2(e, 0.0), t), h - sheet(p + float2(0.0, e), t), e * 1.6));
    float3 col = mix(a, c, smoothstep(-0.9, 0.9, p.x * 0.7 + p.y * 0.35 + h * 0.8));
    col = mix(col, b, smoothstep(0.35, 0.98, n.z));
    float lit = dot(n, normalize(float3(-0.5 + clock.yz.x, -0.7 + clock.yz.y, 0.6)));
    col *= 0.62 + 0.55 * max(lit, 0.0);

    // orb: centre x, centre y, radius (in short sides), softness. Radius 0 means full screen.
    float vis = 1.0;
    if (orb.z > 0.0) {
        float2 d = (frag - orb.xy * size) / m;
        float wob = 0.05 * noiseF(normalize(d + 0.0001) * 1.3 + t * 0.35);
        vis = 1.0 - smoothstep(orb.z * (1.0 - orb.w), orb.z * (1.0 + orb.w), length(d) + wob * orb.z);
    }
    vis *= 1.0 - smoothstep(fade.x, fade.y, uv.y);
    col = mix(base, col, vis);
    col += (hash(floor(frag / max(1.0 * 0.5, 1.0)) + 0.5) - 0.5) * (0.006 + 0.04 * dot(col, float3(0.3, 0.5, 0.2)));
    return half4(half3(clamp(col, 0.0, 1.0)), 1.0h);
}
