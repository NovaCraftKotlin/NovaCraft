#version 450

layout(push_constant) uniform PushConstants {
    mat4 mvp;
    vec4 tint;
    vec4 extra;
} pc;

layout(set = 1, binding = 0) uniform sampler2D uTexture;

layout(location = 0) in vec2 vTexCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    vec4 c = texture(uTexture, vTexCoord) * pc.tint;
    if (c.a < 0.05) {
        discard;
    }
    fragColor = c;
}
