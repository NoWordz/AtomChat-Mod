#version 150

uniform sampler2D Sampler0;
uniform vec2 u_Spacing;
uniform vec2 u_ValidUv;

in vec2 texCoord;

out vec4 fragColor;

// Linear sampling past the captured edge repeats the last texel, even when the
// allocation is larger than the capture. There is no need to fill that padding.
vec4 sampleCapture(vec2 uv, vec2 texel) {
    vec2 halfTexel = texel * 0.5;
    return texture(Sampler0, u_ValidUv.x > 0.0 ? clamp(uv, halfTexel, u_ValidUv - halfTexel) : uv);
}

void main() {
    vec2 texel = 1.0 / vec2(textureSize(Sampler0, 0));
    vec2 offset = texel * u_Spacing;

    vec4 sum = sampleCapture(texCoord, texel);
    sum += sampleCapture(texCoord + vec2( offset.x,  offset.y), texel);
    sum += sampleCapture(texCoord + vec2(-offset.x,  offset.y), texel);
    sum += sampleCapture(texCoord + vec2( offset.x, -offset.y), texel);
    sum += sampleCapture(texCoord + vec2(-offset.x, -offset.y), texel);

    fragColor = vec4(sum.rgb / 5.0, 1.0);
}
