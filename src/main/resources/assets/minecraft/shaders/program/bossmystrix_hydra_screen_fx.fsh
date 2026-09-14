#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;
uniform float Strength;
uniform float Phase;
uniform float Mode;

in vec2 texCoord;
in vec2 oneTexel;
out vec4 fragColor;

vec2 clampUv(vec2 uv) {
    return clamp(uv, oneTexel * 0.75, vec2(1.0) - oneTexel * 0.75);
}

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

void main() {
    float s = clamp(Strength, 0.0, 1.35);
    vec2 centered = texCoord - vec2(0.5);
    float aspect = max(InSize.x / max(InSize.y, 1.0), 0.001);
    vec2 metric = vec2(centered.x * aspect, centered.y);
    float radius = length(metric);
    vec2 direction = centered / max(length(centered), 0.0001);
    vec2 uv = texCoord;

    // Mode 0: roar. A fast radial pressure wobble plus restrained RGB separation and a
    // purple edge grade. No Gaussian blur is used, so the operator panel/world stays crisp.
    if (Mode < 0.5) {
        float wave = sin(radius * 45.0 - Phase * 44.0) * exp(-radius * 1.65);
        float scan = sin((texCoord.y * 92.0) + Phase * 61.0) * 0.5
                   + sin((texCoord.x * 57.0) - Phase * 39.0) * 0.5;
        uv += direction * wave * (0.0065 * s);
        uv.x += scan * (0.0018 * s);
        uv = clampUv(uv);

        float chroma = (0.0025 + 0.0035 * (1.0 - clamp(radius, 0.0, 1.0))) * s;
        vec4 base = texture(DiffuseSampler, uv);
        float red = texture(DiffuseSampler, clampUv(uv + direction * chroma)).r;
        float blue = texture(DiffuseSampler, clampUv(uv - direction * chroma)).b;
        vec3 color = vec3(red, base.g, blue);

        float edge = smoothstep(0.18, 0.76, radius);
        vec3 purple = vec3(0.44, 0.08, 0.68);
        color = mix(color, color * 0.72 + purple * 0.38, edge * 0.42 * s);
        color += purple * (0.035 * s * (0.5 + 0.5 * sin(Phase * 50.0)));
        fragColor = vec4(color, 1.0);
        return;
    }

    // Mode 1: shockwave hit. A screen-space ring races outward from the crosshair and bends
    // the image at the same moment the server launches the player upward.
    if (Mode < 1.5) {
        float ringCenter = mix(0.04, 0.92, clamp(Phase, 0.0, 1.0));
        float delta = radius - ringCenter;
        float ring = exp(-delta * delta * 760.0);
        float tail = exp(-abs(delta) * 12.0) * 0.32;
        uv += direction * (ring * 0.030 + tail * 0.006) * s * (1.0 - Phase * 0.45);
        uv = clampUv(uv);

        float chroma = ring * 0.014 * s;
        vec4 base = texture(DiffuseSampler, uv);
        vec3 color = vec3(
            texture(DiffuseSampler, clampUv(uv + direction * chroma)).r,
            base.g,
            texture(DiffuseSampler, clampUv(uv - direction * chroma)).b
        );
        vec3 flash = mix(vec3(0.78, 0.45, 1.0), vec3(1.0), 0.55);
        color = mix(color, flash, clamp((ring * 0.72 + tail * 0.18) * s, 0.0, 0.82));
        fragColor = vec4(color, 1.0);
        return;
    }

    // Mode 3: shockwave stun. Persistent disorientation until the server confirms all 15 SPACE
    // presses. It deliberately avoids a Gaussian blur: radial wobble, double vision, chromatic
    // separation and a breathing infected-purple vignette sell dizziness while keeping the prompt crisp.
    if (Mode >= 2.5) {
        float pulse = 0.5 + 0.5 * sin(Phase * 6.2831853);
        float spin = sin(Phase * 12.5663706 + radius * 11.0) * (0.020 + pulse * 0.010) * s;
        float cs = cos(spin);
        float sn = sin(spin);
        vec2 rotated = vec2(centered.x * cs - centered.y * sn,
                            centered.x * sn + centered.y * cs);
        uv = rotated + vec2(0.5);

        float radialWave = sin(radius * 26.0 - Phase * 18.0) * exp(-radius * 1.15);
        uv += direction * radialWave * (0.010 + pulse * 0.006) * s;
        uv.x += sin(texCoord.y * 38.0 + Phase * 22.0) * 0.0028 * s;
        uv.y += cos(texCoord.x * 31.0 - Phase * 19.0) * 0.0022 * s;
        uv = clampUv(uv);

        float split = (0.0045 + 0.0040 * pulse + radius * 0.0020) * s;
        vec2 ghostOffset = direction * (0.008 + 0.006 * pulse) * s;
        vec4 base = texture(DiffuseSampler, uv);
        vec3 ghostA = texture(DiffuseSampler, clampUv(uv + ghostOffset)).rgb;
        vec3 ghostB = texture(DiffuseSampler, clampUv(uv - ghostOffset)).rgb;
        vec3 color = mix(base.rgb, (ghostA + ghostB) * 0.5, 0.20 + 0.12 * pulse);
        color.r = mix(color.r, texture(DiffuseSampler, clampUv(uv + direction * split)).r, 0.72);
        color.b = mix(color.b, texture(DiffuseSampler, clampUv(uv - direction * split)).b, 0.72);

        float vignette = smoothstep(0.18, 0.80, radius);
        vec3 infected = vec3(0.48, 0.055, 0.78);
        float gray = dot(color, vec3(0.299, 0.587, 0.114));
        color = mix(color, vec3(gray), (0.10 + pulse * 0.08) * s);
        color = mix(color, color * vec3(0.82, 0.70, 0.98) + infected * 0.42,
                    vignette * (0.48 + pulse * 0.13) * s);
        color += infected * (0.025 + pulse * 0.018) * s;
        fragColor = vec4(color, 1.0);
        return;
    }

    // Mode 2: infected pressure. Inspired by the useful ideas in the supplied shader pack
    // (hue/color bleed, camera shift, vignette), but implemented from scratch for BossMystrix.
    float noise = hash21(floor(texCoord * InSize / 3.0) + vec2(floor(Phase * 37.0)));
    float wobble = sin(texCoord.y * 78.0 + Phase * 35.0)
                 + sin(texCoord.x * 49.0 - Phase * 29.0);
    uv += vec2(wobble * 0.0009, (noise - 0.5) * 0.0016) * s;
    uv = clampUv(uv);

    float split = (0.0018 + noise * 0.0016) * s;
    vec4 base = texture(DiffuseSampler, uv);
    vec3 color = vec3(
        texture(DiffuseSampler, clampUv(uv + vec2(split, 0.0))).r,
        base.g,
        texture(DiffuseSampler, clampUv(uv - vec2(split, 0.0))).b
    );

    float edge = smoothstep(0.16, 0.72, radius);
    float pulse = 0.55 + 0.45 * sin(Phase * 24.0);
    vec3 infected = vec3(0.38, 0.025, 0.62);
    color = mix(color, color * vec3(0.90, 0.72, 1.06) + infected * 0.34,
                edge * (0.38 + pulse * 0.12) * s);
    color += infected * (0.022 * s * pulse);
    fragColor = vec4(color, 1.0);
}
