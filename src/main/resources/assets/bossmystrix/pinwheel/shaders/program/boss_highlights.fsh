uniform sampler2D DiffuseSampler0;
in vec2 texCoord;
out vec4 fragColor;

float lum(vec3 c) { return dot(c, vec3(0.2126, 0.7152, 0.0722)); }
float sat(vec3 c) { return max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b)); }

void main() {
    vec3 c = texture(DiffuseSampler0, texCoord).rgb;
    float selective = smoothstep(0.54, 1.20, lum(c)) * smoothstep(0.10, 0.58, sat(c));
    selective += smoothstep(0.86, 1.25, max(c.r, max(c.g, c.b))) * 0.24;
    fragColor = vec4(c * clamp(selective, 0.0, 1.0), 1.0);
}
