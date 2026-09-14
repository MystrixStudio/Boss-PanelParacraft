uniform sampler2D DiffuseSampler0;
in vec2 texCoord;
out vec4 fragColor;
void main() {
    vec2 px = 1.0 / vec2(textureSize(DiffuseSampler0, 0));
    vec3 c = texture(DiffuseSampler0, texCoord).rgb * 0.227027;
    c += texture(DiffuseSampler0, texCoord + vec2(px.x * 1.384615, 0.0)).rgb * 0.316216;
    c += texture(DiffuseSampler0, texCoord - vec2(px.x * 1.384615, 0.0)).rgb * 0.316216;
    c += texture(DiffuseSampler0, texCoord + vec2(px.x * 3.230769, 0.0)).rgb * 0.070270;
    c += texture(DiffuseSampler0, texCoord - vec2(px.x * 3.230769, 0.0)).rgb * 0.070270;
    fragColor = vec4(c, 1.0);
}
