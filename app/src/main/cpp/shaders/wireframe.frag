#version 450

layout(push_constant) uniform PushConstants {
    mat4 mvp;
    vec4 color;
    vec4 extra;
} pc;

layout(location = 0) out vec4 fragColor;

void main() {
    fragColor = pc.color;
}
