#version 450

layout(push_constant) uniform PushConstants {
    mat4 mvp;
    vec4 color;
    vec4 extra;
} pc;

layout(location = 0) in vec3 aPosition;

void main() {
    vec4 clip = pc.mvp * vec4(aPosition, 1.0);
    clip.y = -clip.y;
    clip.z = (clip.z + clip.w) * 0.5;
    gl_Position = clip;
}
