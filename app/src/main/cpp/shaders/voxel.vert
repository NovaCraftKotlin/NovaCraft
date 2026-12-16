#version 450

layout(set = 0, binding = 0) uniform SceneUBO {
    vec4 camPos_skyIntensity;
    vec4 sunColor_fogStart;
    vec4 ambColor_fogEnd;
    vec4 fogColor_alpha;
} ubo;

layout(push_constant) uniform PushConstants {
    mat4 mvp;
    vec4 sunDir_useOverride;
    vec4 overrideLight_pad;
} pc;

layout(location = 0) in vec3 aPosition;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aTexCoord;
layout(location = 3) in float aAO;
layout(location = 4) in vec2 aLight;

layout(location = 0) out vec2 vTexCoord;
layout(location = 1) out vec3 vLighting;
layout(location = 2) out float vDistance;

void main() {
    vec4 clip = pc.mvp * vec4(aPosition, 1.0);
    clip.y = -clip.y;
    clip.z = (clip.z + clip.w) * 0.5;
    gl_Position = clip;

    vTexCoord = aTexCoord;

    float skyL = clamp(aLight.x, 0.0, 1.0);
    float blockL = clamp(aLight.y, 0.0, 1.0);

    float diffuse = max(dot(aNormal, pc.sunDir_useOverride.xyz), 0.0);
    vec3 skyDirect = ubo.sunColor_fogStart.rgb * diffuse;
    vec3 skyBase = ubo.ambColor_fogEnd.rgb;
    vec3 skyTerm = (skyBase + skyDirect * ubo.camPos_skyIntensity.w) * skyL;

    float warmCurve = pow(blockL, 1.25);
    vec3 blockTerm = vec3(1.06, 0.78, 0.44) * warmCurve;
    vec3 caveFloor = vec3(0.055, 0.060, 0.080);

    vec3 combined = max(caveFloor, max(skyTerm, blockTerm) + min(skyTerm, blockTerm) * 0.28);
    vLighting = combined * aAO;
    vDistance = length(ubo.camPos_skyIntensity.xyz - aPosition);
}
