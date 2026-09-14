uniform sampler2D DiffuseSampler0;
uniform sampler2D BloomSampler;
uniform float Profile;
uniform float Mode;
uniform float Phase;
uniform float Strength;
uniform float Quality;
in vec2 texCoord;
out vec4 fragColor;

vec2 safeUv(vec2 uv) {
    vec2 px = 1.0 / max(vec2(textureSize(DiffuseSampler0, 0)), vec2(1.0));
    return clamp(uv, px, vec2(1.0) - px);
}

float luminance(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
float saturation(vec3 c) { return max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b)); }

void main() {
    float s = clamp(Strength, 0.0, 1.35);
    vec2 centered = texCoord - 0.5;
    float radius = max(length(centered), 0.0001);
    vec2 radial = centered / radius;
    vec2 tangent = vec2(-radial.y, radial.x);

    float hydra = 1.0 - step(0.5, Profile);
    float crystal = step(0.5, Profile) * (1.0 - step(1.5, Profile));
    float thunder = step(1.5, Profile);

    vec3 primary = hydra * vec3(0.68, 0.035, 0.92)
                 + crystal * vec3(0.10, 0.78, 1.00)
                 + thunder * vec3(0.68, 0.045, 1.00);
    vec3 secondary = hydra * vec3(0.11, 0.72, 1.00)
                   + crystal * vec3(0.80, 0.96, 1.00)
                   + thunder * vec3(0.015, 0.56, 1.00);

    float shockRadius = mix(0.08, 0.82, smoothstep(0.0, 1.0, Phase));
    float shock = exp(-pow((radius - shockRadius) * (24.0 + Mode * 3.0), 2.0));
    float angular = sin(atan(centered.y, centered.x) * (6.0 + Mode) + Phase * 20.0 + radius * 22.0);
    float tear = pow(max(0.0, angular), 8.0) * smoothstep(0.10, 0.68, radius) * (1.0 - smoothstep(0.68, 0.96, radius));

    float warp = (shock * 0.0038 + tear * 0.0018 * thunder + tear * 0.0011 * hydra) * s;
    float prismWave = sin(radius * 42.0 - Phase * 18.0 + atan(centered.y, centered.x) * 5.0);
    vec2 profileWarp = radial * prismWave * crystal * 0.0014 * s
                     + tangent * sin(Phase * 16.0 + radius * 28.0) * thunder * 0.0011 * s
                     - radial * tear * hydra * 0.0009 * s;
    vec2 uv = safeUv(texCoord + radial * warp + tangent * tear * 0.0012 * s + profileWarp);
    vec3 base = texture(DiffuseSampler0, uv).rgb;

    float split = (0.0008 + 0.0011 * Mode + shock * 0.0028) * s;
    vec3 chroma = vec3(
        texture(DiffuseSampler0, safeUv(uv + tangent * split)).r,
        base.g,
        texture(DiffuseSampler0, safeUv(uv - tangent * split)).b
    );

    // Selective bloom: saturated emissive-looking pixels bloom more than white UI/stone.
    vec2 px = 1.0 / max(vec2(textureSize(DiffuseSampler0, 0)), vec2(1.0));
    vec3 glow = vec3(0.0);
    float taps = Quality >= 2.5 ? 2.0 : 1.0;
    for (int i = 1; i <= 2; i++) {
        float enabled = step(float(i), taps);
        vec2 o = px * float(i) * (1.6 + Quality * 0.45);
        glow += texture(DiffuseSampler0, safeUv(uv + vec2(o.x, 0))).rgb * enabled;
        glow += texture(DiffuseSampler0, safeUv(uv - vec2(o.x, 0))).rgb * enabled;
        glow += texture(DiffuseSampler0, safeUv(uv + vec2(0, o.y))).rgb * enabled;
        glow += texture(DiffuseSampler0, safeUv(uv - vec2(0, o.y))).rgb * enabled;
    }
    glow /= max(4.0, 4.0 * taps);
    float bright = smoothstep(0.62, 1.25, luminance(glow)) * smoothstep(0.12, 0.72, saturation(glow));

    vec3 color = mix(base, chroma, clamp(0.16 * s + shock * 0.22 * s, 0.0, 0.46));
    vec3 bloomTex = texture(BloomSampler, safeUv(texCoord)).rgb;
    float bloomPower = (0.18 + 0.08 * min(Quality, 3.0)) * s;
    color += glow * bright * (0.08 + 0.07 * min(Quality, 3.0)) * s;
    color += bloomTex * bloomPower;
    color = mix(color, color * 0.90 + primary * 0.18 + secondary * 0.07, clamp((shock * 0.55 + tear * 0.18) * s, 0.0, 0.38));

    // Crystal stays clean/prismatic; Hydra gets heavier edge pressure; Thunder gets harder energy contrast.
    float vignette = smoothstep(0.60, 0.98, radius) * s * (hydra * 0.10 + crystal * 0.035 + thunder * 0.065);
    color *= 1.0 - vignette;
    float exposure = 1.0 + shock * s * (crystal * 0.045 + thunder * 0.075) - hydra * tear * 0.035 * s;
    color *= exposure;

    fragColor = vec4(clamp(color, 0.0, 1.45), 1.0);
}
