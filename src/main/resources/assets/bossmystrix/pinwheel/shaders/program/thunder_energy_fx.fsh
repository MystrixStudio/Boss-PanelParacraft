uniform sampler2D DiffuseSampler0;
uniform float Strength;
uniform float Phase;
uniform float Mode;
in vec2 texCoord;
out vec4 fragColor;

const float PI = 3.14159265359;

vec2 safeUv(vec2 uv) {
    vec2 px = 0.75 / max(vec2(textureSize(DiffuseSampler0, 0)), vec2(1.0));
    return clamp(uv, px, vec2(1.0) - px);
}

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

void main() {
    float s = clamp(Strength, 0.0, 1.35);
    float heavy = step(1.5, Mode);
    float cataclysm = step(2.5, Mode);
    vec2 centered = texCoord - vec2(0.5);
    float radius = max(length(centered), 0.0001);
    vec2 radial = centered / radius;
    float angle = atan(centered.y, centered.x);

    // Two readable distortion languages: a traveling radial shock-front and angular reality tears.
    float shockRadius = mix(0.05, 0.78, smoothstep(0.0, 1.0, Phase));
    float shock = exp(-pow((radius - shockRadius) * (28.0 + Mode * 5.0), 2.0));
    float spokes = sin(angle * (7.0 + Mode * 2.0) + Phase * 24.0 + radius * 34.0);
    float tear = pow(max(0.0, spokes), 8.0) * smoothstep(0.08, 0.62, radius) * (1.0 - smoothstep(0.62, 0.92, radius));
    float scan = sin((texCoord.y + texCoord.x * 0.18) * (82.0 + Mode * 19.0) + Phase * 54.0);

    float radialWarp = shock * (0.0050 + heavy * 0.0065 + cataclysm * 0.0040) * s;
    float tearWarp = tear * (0.0015 + cataclysm * 0.0038) * s;
    vec2 tangent = vec2(-radial.y, radial.x);
    vec2 uv = safeUv(texCoord + radial * radialWarp + tangent * tearWarp + vec2(scan, -scan * 0.32) * (0.0008 + heavy * 0.0011) * s);

    // Purple↔blue chromatic separation follows the shock instead of being a flat screen filter.
    float edge = smoothstep(0.24, 0.82, radius);
    float split = (0.0014 + heavy * 0.0026 + shock * 0.0042 + cataclysm * 0.0018) * s * (0.38 + edge * 0.62);
    vec3 base = texture(DiffuseSampler0, uv).rgb;
    vec3 chroma = vec3(
        texture(DiffuseSampler0, safeUv(uv + tangent * split)).r,
        base.g,
        texture(DiffuseSampler0, safeUv(uv - tangent * split)).b
    );

    vec3 violet = vec3(0.58, 0.035, 1.0);
    vec3 electricBlue = vec3(0.015, 0.48, 1.0);
    vec3 paleCore = vec3(0.82, 0.90, 1.0);
    float energyMix = clamp(0.5 + 0.5 * sin(angle * 2.0 - Phase * 2.0 * PI + radius * 7.0), 0.0, 1.0);
    vec3 energy = mix(violet, electricBlue, energyMix);

    float vein = tear * (0.18 + cataclysm * 0.22) * s;
    float rim = shock * (0.22 + heavy * 0.16) * s;
    float pulse = max(0.0, sin(Phase * PI)) * cataclysm;
    float centerBloom = exp(-radius * (9.0 - cataclysm * 2.0)) * pulse * 0.22 * s;
    float grain = (hash21(floor(texCoord * vec2(textureSize(DiffuseSampler0, 0)) / 3.0) + Phase * 71.0) - 0.5) * 0.018 * s * heavy;

    vec3 color = chroma;
    color = mix(color, color * 0.86 + energy * 0.28, clamp(edge * 0.12 * s + vein + rim * 0.55, 0.0, 0.55));
    color = mix(color, paleCore, clamp(rim * 0.34 + centerBloom, 0.0, 0.34));
    color += grain;

    // Keep HUD/playability readable: darkest vignette is intentionally modest.
    float vignette = smoothstep(0.58, 0.94, radius) * (0.035 + cataclysm * 0.055) * s;
    color *= 1.0 - vignette;
    fragColor = vec4(clamp(color, 0.0, 1.35), 1.0);
}
