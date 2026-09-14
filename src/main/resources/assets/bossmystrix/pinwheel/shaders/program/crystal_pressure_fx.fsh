uniform sampler2D DiffuseSampler0;
uniform float Strength;
uniform float Phase;
uniform float Mode;

in vec2 texCoord;
out vec4 fragColor;

vec2 texelSize() {
    ivec2 size = textureSize(DiffuseSampler0, 0);
    return 1.0 / max(vec2(size), vec2(1.0));
}

vec2 safeUv(vec2 uv) {
    vec2 px = texelSize() * 0.8;
    return clamp(uv, px, vec2(1.0) - px);
}

void main() {
    // R65: NO screen-space expanding rings. World shockwaves, particles and Veil lights still
    // exist in 3D; this pass is restricted to short tint/chromatic/micro-distortion accents.
    float s = clamp(Strength, 0.0, 1.55);
    vec2 size = max(vec2(textureSize(DiffuseSampler0, 0)), vec2(1.0));
    float aspect = max(size.x / size.y, 0.001);
    vec2 centered = texCoord - vec2(0.5);
    vec2 metric = vec2(centered.x * aspect, centered.y);
    float radius = length(metric);
    float edge = smoothstep(0.28, 0.94, radius);
    vec2 uv = texCoord;

    // 0 WALK/ground pressure: almost invisible vertical weight pulse, no radial propagation.
    if (Mode < 0.5) {
        float kick = sin(Phase * 3.14159265) * (1.0 - Phase);
        uv.y += kick * 0.0018 * s;
        uv = safeUv(uv);
        vec3 c = texture(DiffuseSampler0, uv).rgb;
        c = mix(c, c * vec3(0.97, 0.94, 1.03) + vec3(0.20, 0.02, 0.34) * 0.08,
                edge * 0.16 * min(s, 1.0));
        fragColor = vec4(c, 1.0);
        return;
    }

    // 1 SPRINT: directional vibration + small horizontal RGB split. No circular wave.
    if (Mode < 1.5) {
        float vibration = sin(texCoord.y * 62.0 + Phase * 43.0) * 0.0016 * s;
        uv.x += vibration;
        uv = safeUv(uv);
        float split = 0.0022 * s * (0.35 + edge * 0.65);
        vec3 base = texture(DiffuseSampler0, uv).rgb;
        vec3 c = vec3(
            texture(DiffuseSampler0, safeUv(uv + vec2(split, 0.0))).r,
            base.g,
            texture(DiffuseSampler0, safeUv(uv - vec2(split, 0.0))).b
        );
        c = mix(c, c * 0.92 + vec3(0.34, 0.04, 0.56) * 0.12, edge * 0.22 * min(s, 1.15));
        fragColor = vec4(c, 1.0);
        return;
    }

    // 2 STOMP / BODY CONTACT: short screen shear/flash only; the visible shockwave remains in-world.
    if (Mode < 2.5) {
        float pulse = max(0.0, 1.0 - Phase * 1.45);
        uv.x += sin(texCoord.y * 82.0 + Phase * 31.0) * 0.0026 * s * pulse;
        uv.y -= pulse * 0.0022 * s;
        uv = safeUv(uv);
        float split = 0.0034 * s * pulse;
        vec3 base = texture(DiffuseSampler0, uv).rgb;
        vec3 c = vec3(
            texture(DiffuseSampler0, safeUv(uv + vec2(split, 0.0))).r,
            base.g,
            texture(DiffuseSampler0, safeUv(uv - vec2(split, 0.0))).b
        );
        c = mix(c, vec3(0.92, 0.69, 1.0), clamp(pulse * 0.24 * s, 0.0, 0.34));
        c = mix(c, c * 0.90 + vec3(0.28, 0.02, 0.48) * 0.14, edge * 0.18 * min(s, 1.25));
        fragColor = vec4(c, 1.0);
        return;
    }

    // 3 DIVE / heavy impact: brief non-radial fracture and edge flash.
    if (Mode < 3.5) {
        float pulse = max(0.0, 1.0 - Phase * 1.18);
        uv.x += sin(texCoord.y * 96.0 + Phase * 48.0) * 0.0030 * s * pulse;
        uv.y += cos(texCoord.x * 74.0 - Phase * 39.0) * 0.0014 * s * pulse;
        uv = safeUv(uv);
        float split = (0.0030 + 0.0020 * pulse) * s;
        vec3 base = texture(DiffuseSampler0, uv).rgb;
        vec3 c = vec3(
            texture(DiffuseSampler0, safeUv(uv + vec2(split, 0.0))).r,
            base.g,
            texture(DiffuseSampler0, safeUv(uv - vec2(split, 0.0))).b
        );
        c = mix(c, vec3(0.95, 0.76, 1.0), clamp(pulse * 0.30 * s, 0.0, 0.42));
        fragColor = vec4(c, 1.0);
        return;
    }

    // 4 PROJECTILE: restrained edge charge, no radial wobble.
    if (Mode < 4.5) {
        uv.x += sin(texCoord.y * 52.0 + Phase * 30.0) * 0.0009 * s;
        uv = safeUv(uv);
        vec3 c = texture(DiffuseSampler0, uv).rgb;
        c = mix(c, c * vec3(0.96, 0.91, 1.04) + vec3(0.30, 0.03, 0.50) * 0.10,
                edge * 0.20 * min(s, 1.0));
        fragColor = vec4(c, 1.0);
        return;
    }

    // 5 BARRAGE / meteor storm: directional storm shimmer + mild chromatic edge.
    if (Mode < 5.5) {
        uv.x += sin(texCoord.y * 88.0 + Phase * 63.0) * 0.0015 * s;
        uv.y += sin(texCoord.x * 64.0 - Phase * 37.0) * 0.0007 * s;
        uv = safeUv(uv);
        float split = 0.0024 * s * (0.4 + edge * 0.6);
        vec3 base = texture(DiffuseSampler0, uv).rgb;
        vec3 c = vec3(
            texture(DiffuseSampler0, safeUv(uv + vec2(split, 0.0))).r,
            base.g,
            texture(DiffuseSampler0, safeUv(uv - vec2(split, 0.0))).b
        );
        c = mix(c, c * 0.90 + vec3(0.31, 0.02, 0.54) * 0.12, edge * 0.20 * min(s, 1.25));
        fragColor = vec4(c, 1.0);
        return;
    }

    // 6 ARENA TELEGRAPH: subtle grid/color tension. The actual warning geometry is in the world.
    if (Mode < 6.5) {
        float grid = sin((texCoord.x + texCoord.y) * 180.0 + Phase * 52.0) * 0.5 + 0.5;
        uv.x += sin(texCoord.y * 108.0 + Phase * 69.0) * 0.0008 * s * edge;
        uv = safeUv(uv);
        vec3 c = texture(DiffuseSampler0, uv).rgb;
        float violet = edge * (0.04 + 0.045 * grid) * min(s, 1.15);
        c = mix(c, c * 0.94 + vec3(0.30, 0.02, 0.48) * 0.11, violet);
        fragColor = vec4(c, 1.0);
        return;
    }

    // 7 CATACLYSM: stronger directional fracture, still no expanding screen rings.
    float pulse = max(0.0, 1.0 - Phase * 0.92);
    uv.x += sin(texCoord.y * 124.0 + Phase * 83.0) * 0.0020 * s * pulse;
    uv.y += cos(texCoord.x * 116.0 - Phase * 71.0) * 0.0012 * s * pulse;
    uv = safeUv(uv);
    float split = (0.0032 + edge * 0.0026) * s * (0.55 + 0.45 * pulse);
    vec3 base = texture(DiffuseSampler0, uv).rgb;
    vec3 c = vec3(
        texture(DiffuseSampler0, safeUv(uv + vec2(split, 0.0))).r,
        base.g,
        texture(DiffuseSampler0, safeUv(uv - vec2(split, 0.0))).b
    );
    c = mix(c, c * 0.84 + vec3(0.38, 0.01, 0.62) * 0.18, edge * 0.28 * min(s, 1.35));
    c = mix(c, vec3(0.98, 0.80, 1.0), clamp(pulse * 0.18 * s, 0.0, 0.28));
    fragColor = vec4(c, 1.0);
}
