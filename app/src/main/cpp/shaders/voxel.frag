#version 450

layout(set = 0, binding = 0) uniform SceneUBO {
    vec4 camPos_skyIntensity;
    vec4 sunColor_fogStart;
    vec4 ambColor_fogEnd;
    vec4 fogColor_alpha;
} ubo;

layout(set = 1, binding = 0) uniform sampler2D uTexture;

layout(location = 0) in vec2 vTexCoord;
layout(location = 1) in vec3 vLighting;
layout(location = 2) in float vDistance;

layout(location = 0) out vec4 fragColor;

void main() {
    vec4 texColor = texture(uTexture, vTexCoord);
    if (texColor.a < 0.1) {
        discard;
    }

    vec3 rgb = texColor.rgb * vLighting;
    float fogStart = ubo.sunColor_fogStart.w;
    float fogEnd = ubo.ambColor_fogEnd.w;
    float fogFactor = clamp((vDistance - fogStart) / max(fogEnd - fogStart, 0.001), 0.0, 1.0);
    vec3 finalColor = mix(rgb, ubo.fogColor_alpha.rgb, fogFactor);
    fragColor = vec4(finalColor, texColor.a * ubo.fogColor_alpha.w);
}
