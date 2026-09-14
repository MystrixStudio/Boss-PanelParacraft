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

vec2 clampUv(vec2 uv) {
    vec2 px = texelSize() * 0.75;
    return clamp(uv, px, vec2(1.0) - px);
}

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

void main() {
    float s = clamp(Strength, 0.0, 1.35);
    vec2 screenSize = max(vec2(textureSize(DiffuseSampler0, 0)), vec2(1.0));
    vec2 centered = texCoord - vec2(0.5);
    float aspect = max(screenSize.x / screenSize.y, 0.001);
    vec2 metric = vec2(centered.x * aspect, centered.y);
    float radius = length(metric);
    vec2 direction = centered / max(length(centered), 0.0001);
    vec2 uv = texCoord;

    // 0 = ROAR. One-pass pressure wave + restrained chromatic separation.
    if (Mode < 0.5) {
        float wave = sin(radius * 44.0 - Phase * 43.0) * exp(-radius * 1.68);
        float scan = sin(texCoord.y * 80.0 + Phase * 57.0) * 0.5
                   + sin(texCoord.x * 52.0 - Phase * 37.0) * 0.5;
        uv += direction * wave * (0.0062 * s);
        uv.x += scan * (0.0015 * s);
        uv = clampUv(uv);

        float chroma = (0.0022 + 0.0032 * (1.0 - clamp(radius, 0.0, 1.0))) * s;
        vec4 base = texture(DiffuseSampler0, uv);
        vec3 color = vec3(
            texture(DiffuseSampler0, clampUv(uv + direction * chroma)).r,
            base.g,
            texture(DiffuseSampler0, clampUv(uv - direction * chroma)).b
        );
        float edge = smoothstep(0.20, 0.76, radius);
        vec3 infected = vec3(0.45, 0.07, 0.70);
        color = mix(color, color * 0.75 + infected * 0.34, edge * 0.38 * s);
        fragColor = vec4(color, 1.0);
        return;
    }

    // 1 = IMPACT/LANDING. Expanding shock ring; no blur and only three main samples.
    if (Mode < 1.5) {
        float ringCenter = mix(0.035, 0.94, clamp(Phase, 0.0, 1.0));
        float delta = radius - ringCenter;
        float ring = exp(-delta * delta * 720.0);
        float tail = exp(-abs(delta) * 12.0) * 0.30;
        uv += direction * (ring * 0.028 + tail * 0.0055) * s * (1.0 - Phase * 0.48);
        uv = clampUv(uv);

        float chroma = ring * 0.012 * s;
        vec4 base = texture(DiffuseSampler0, uv);
        vec3 color = vec3(
            texture(DiffuseSampler0, clampUv(uv + direction * chroma)).r,
            base.g,
            texture(DiffuseSampler0, clampUv(uv - direction * chroma)).b
        );
        vec3 flash = vec3(0.88, 0.58, 1.0);
        color = mix(color, flash, clamp((ring * 0.65 + tail * 0.15) * s, 0.0, 0.72));
        fragColor = vec4(color, 1.0);
        return;
    }

    // 2 = CORRUPTION/SUMMON/FIREBALL WARNING. Edge-biased so the crosshair remains readable.
    if (Mode < 2.5) {
        float noise = hash21(floor(texCoord * screenSize / 4.0) + vec2(floor(Phase * 31.0)));
        float wobble = sin(texCoord.y * 72.0 + Phase * 31.0)
                     + sin(texCoord.x * 47.0 - Phase * 27.0);
        uv += vec2(wobble * 0.00075, (noise - 0.5) * 0.00125) * s;
        uv = clampUv(uv);

        float split = (0.0015 + noise * 0.0013) * s;
        vec4 base = texture(DiffuseSampler0, uv);
        vec3 color = vec3(
            texture(DiffuseSampler0, clampUv(uv + vec2(split, 0.0))).r,
            base.g,
            texture(DiffuseSampler0, clampUv(uv - vec2(split, 0.0))).b
        );
        float edge = smoothstep(0.18, 0.74, radius);
        float pulse = 0.56 + 0.44 * sin(Phase * 22.0);
        vec3 infected = vec3(0.39, 0.025, 0.64);
        color = mix(color, color * vec3(0.91, 0.76, 1.04) + infected * 0.31,
                    edge * (0.34 + pulse * 0.10) * s);
        fragColor = vec4(color, 1.0);
        return;
    }

    // 3 = STUN/QTE. Persistent but still a single pass; no Gaussian blur.
    if (Mode < 3.5) {
        float pulse = 0.5 + 0.5 * sin(Phase * 6.2831853);
        float spin = sin(Phase * 12.5663706 + radius * 10.0) * (0.017 + pulse * 0.008) * s;
        float cs = cos(spin);
        float sn = sin(spin);
        vec2 rotated = vec2(centered.x * cs - centered.y * sn,
                            centered.x * sn + centered.y * cs);
        uv = rotated + vec2(0.5);

        float radialWave = sin(radius * 25.0 - Phase * 17.0) * exp(-radius * 1.18);
        uv += direction * radialWave * (0.0085 + pulse * 0.0045) * s;
        uv.x += sin(texCoord.y * 35.0 + Phase * 21.0) * 0.0022 * s;
        uv = clampUv(uv);

        float split = (0.0038 + 0.0032 * pulse) * s;
        vec2 ghostOffset = direction * (0.006 + 0.004 * pulse) * s;
        vec4 base = texture(DiffuseSampler0, uv);
        vec3 ghostA = texture(DiffuseSampler0, clampUv(uv + ghostOffset)).rgb;
        vec3 ghostB = texture(DiffuseSampler0, clampUv(uv - ghostOffset)).rgb;
        vec3 color = mix(base.rgb, (ghostA + ghostB) * 0.5, 0.16 + 0.10 * pulse);
        color.r = mix(color.r, texture(DiffuseSampler0, clampUv(uv + direction * split)).r, 0.62);
        color.b = mix(color.b, texture(DiffuseSampler0, clampUv(uv - direction * split)).b, 0.62);

        float vignette = smoothstep(0.20, 0.80, radius);
        vec3 infected = vec3(0.48, 0.055, 0.78);
        float gray = dot(color, vec3(0.299, 0.587, 0.114));
        color = mix(color, vec3(gray), (0.08 + pulse * 0.06) * s);
        color = mix(color, color * vec3(0.84, 0.73, 0.98) + infected * 0.38,
                    vignette * (0.42 + pulse * 0.10) * s);
        fragColor = vec4(color, 1.0);
        return;
    }

    // 4 = FLAMETHROWER HEAT. Cheap refraction near center + hot purple/cyan edge tint.
    if (Mode < 4.5) {
        float heatMask = (1.0 - smoothstep(0.10, 0.86, radius));
        float heatWave = sin(texCoord.y * 96.0 + Phase * 48.0)
                       + sin(texCoord.x * 63.0 - Phase * 34.0);
        uv += vec2(heatWave * 0.0014, sin(texCoord.x * 44.0 + Phase * 41.0) * 0.0010)
            * heatMask * s;
        uv = clampUv(uv);

        vec3 color = texture(DiffuseSampler0, uv).rgb;
        float edge = smoothstep(0.32, 0.82, radius);
        vec3 hot = mix(vec3(0.16, 0.72, 1.0), vec3(0.64, 0.08, 0.95),
                       0.5 + 0.5 * sin(Phase * 10.0));
        color = mix(color, color * 0.92 + hot * 0.18, (0.18 + edge * 0.18) * s);
        fragColor = vec4(color, 1.0);
        return;
    }

    // 5 = ABYSSAL DISORIENTATION potion. Drain almost all saturation while retaining enough
    // cyan/violet information to keep attacks readable. No blur and no extra framebuffer.
    if (Mode < 5.5) {
        vec3 color = texture(DiffuseSampler0, texCoord).rgb;
        float gray = dot(color, vec3(0.299, 0.587, 0.114));
        float desaturation = 0.88 * clamp(s, 0.0, 1.0);
        color = mix(color, vec3(gray), desaturation);

        float edge = smoothstep(0.22, 0.82, radius);
        float pulse = 0.5 + 0.5 * sin(Phase * 12.5663706);
        vec3 abyss = vec3(0.16, 0.24, 0.43);
        color = mix(color, color * 0.82 + abyss * 0.24, edge * (0.32 + pulse * 0.05) * s);
        color *= 1.0 - edge * 0.12 * s;
        fragColor = vec4(color, 1.0);
        return;
    }

    // 6 = INVERTED REALITY potion. Rotate the WORLD framebuffer around its center. The GUI/HUD
    // renders after this pass, so controls and potion timers remain readable while the arena flips.
    // Strength is the transition envelope: 0 -> normal, 1 -> exactly 180 degrees.
    float angle = 3.14159265359 * clamp(s, 0.0, 1.0);
    float cs = cos(angle);
    float sn = sin(angle);
    vec2 p = vec2(centered.x * aspect, centered.y);
    vec2 rp = vec2(p.x * cs - p.y * sn, p.x * sn + p.y * cs);
    uv = vec2(rp.x / aspect, rp.y) + vec2(0.5);
    uv = clampUv(uv);

    vec3 color = texture(DiffuseSampler0, uv).rgb;
    float transition = sin(angle); // strongest while entering/exiting, zero at 0/180.
    float split = 0.0032 * abs(transition);
    if (split > 0.00001) {
        color.r = texture(DiffuseSampler0, clampUv(uv + vec2(split, 0.0))).r;
        color.b = texture(DiffuseSampler0, clampUv(uv - vec2(split, 0.0))).b;
    }
    float invertedEdge = smoothstep(0.30, 0.88, radius);
    vec3 violet = vec3(0.42, 0.05, 0.70);
    color = mix(color, color * 0.92 + violet * 0.12, invertedEdge * 0.18 * s);
    fragColor = vec4(color, 1.0);
}
