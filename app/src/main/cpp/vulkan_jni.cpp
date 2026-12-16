#include <jni.h>
#include <android/native_window_jni.h>
#include "vulkan_renderer.h"

namespace {
VulkanRenderer gRenderer;
}

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_example_game_engine_VulkanBridge_nativeIsSupported(JNIEnv* /*env*/, jobject /*thiz*/) {
    return gRenderer.isSupported() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jstring JNICALL
Java_com_example_game_engine_VulkanBridge_nativeGetDeviceInfo(JNIEnv* env, jobject /*thiz*/) {
    return env->NewStringUTF(gRenderer.getDeviceInfo().c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_example_game_engine_VulkanBridge_nativeInitSurface(
    JNIEnv* env, jobject /*thiz*/, jobject surface, jint width, jint height) {
    ANativeWindow* window = ANativeWindow_fromSurface(env, surface);
    if (!window) return JNI_FALSE;
    bool ok = gRenderer.initSurface(window, width, height);
    ANativeWindow_release(window);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_game_engine_VulkanBridge_nativeResizeSurface(
    JNIEnv* /*env*/, jobject /*thiz*/, jint width, jint height) {
    return gRenderer.resize(width, height) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_game_engine_VulkanBridge_nativeDestroySurface(JNIEnv* /*env*/, jobject /*thiz*/) {
    gRenderer.destroySurface();
}

JNIEXPORT jboolean JNICALL
Java_com_example_game_engine_VulkanBridge_nativeUploadTextureRGBA(
    JNIEnv* env, jobject /*thiz*/, jint slot, jbyteArray rgbaBytes, jint width, jint height) {
    jbyte* ptr = env->GetByteArrayElements(rgbaBytes, nullptr);
    if (!ptr) return JNI_FALSE;
    bool ok = gRenderer.uploadTextureRGBA(slot, reinterpret_cast<const uint8_t*>(ptr), width, height);
    env->ReleaseByteArrayElements(rgbaBytes, ptr, JNI_ABORT);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_example_game_engine_VulkanBridge_nativeHasChunkMeshVersion(
    JNIEnv* /*env*/, jobject /*thiz*/, jint chunkX, jint chunkZ, jboolean translucent, jint version) {
    return gRenderer.hasChunkMeshVersion(chunkX, chunkZ, translucent == JNI_TRUE, static_cast<uint32_t>(version))
        ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_game_engine_VulkanBridge_nativeUploadChunkMeshDirect(
    JNIEnv* env, jobject /*thiz*/, jint chunkX, jint chunkZ, jboolean translucent, jint version,
    jobject directFloatBuffer, jint floatCount) {
    const float* ptr = directFloatBuffer
        ? reinterpret_cast<const float*>(env->GetDirectBufferAddress(directFloatBuffer))
        : nullptr;
    gRenderer.uploadChunkMesh(chunkX, chunkZ, translucent == JNI_TRUE, static_cast<uint32_t>(version), ptr, floatCount);
}

JNIEXPORT void JNICALL
Java_com_example_game_engine_VulkanBridge_nativeClearChunkMeshes(JNIEnv* /*env*/, jobject /*thiz*/) {
    gRenderer.clearChunkMeshes();
}

JNIEXPORT void JNICALL
Java_com_example_game_engine_VulkanBridge_nativeUploadStaticMeshDirect(
    JNIEnv* env, jobject /*thiz*/, jint staticId, jobject directFloatBuffer, jint floatCount) {
    const float* ptr = directFloatBuffer
        ? reinterpret_cast<const float*>(env->GetDirectBufferAddress(directFloatBuffer))
        : nullptr;
    gRenderer.uploadStaticMesh(staticId, ptr, floatCount);
}

JNIEXPORT jboolean JNICALL
Java_com_example_game_engine_VulkanBridge_nativeBeginFrame(
    JNIEnv* /*env*/, jobject /*thiz*/, jfloat r, jfloat g, jfloat b) {
    return gRenderer.beginFrame(r, g, b) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_example_game_engine_VulkanBridge_nativeClearDepth(JNIEnv* /*env*/, jobject /*thiz*/) {
    gRenderer.clearDepth();
}

JNIEXPORT void JNICALL
Java_com_example_game_engine_VulkanBridge_nativeBindPipeline(JNIEnv* /*env*/, jobject /*thiz*/, jint kind) {
    gRenderer.bindPipeline(static_cast<PipelineKind>(kind));
}

JNIEXPORT void JNICALL
Java_com_example_game_engine_VulkanBridge_nativeBindTexture(JNIEnv* /*env*/, jobject /*thiz*/, jint slot) {
    gRenderer.bindTexture(slot);
}

JNIEXPORT void JNICALL
Java_com_example_game_engine_VulkanBridge_nativePushSceneUBO(
    JNIEnv* /*env*/, jobject /*thiz*/,
    jfloat camX, jfloat camY, jfloat camZ, jfloat skyIntensity,
    jfloat sunR, jfloat sunG, jfloat sunB, jfloat fogStart,
    jfloat ambR, jfloat ambG, jfloat ambB, jfloat fogEnd,
    jfloat fogR, jfloat fogG, jfloat fogB, jfloat alphaMultiplier) {
    SceneUBOData ubo{};
    ubo.camPos[0] = camX; ubo.camPos[1] = camY; ubo.camPos[2] = camZ; ubo.skyIntensity = skyIntensity;
    ubo.sunColor[0] = sunR; ubo.sunColor[1] = sunG; ubo.sunColor[2] = sunB; ubo.fogStart = fogStart;
    ubo.ambColor[0] = ambR; ubo.ambColor[1] = ambG; ubo.ambColor[2] = ambB; ubo.fogEnd = fogEnd;
    ubo.fogColor[0] = fogR; ubo.fogColor[1] = fogG; ubo.fogColor[2] = fogB; ubo.alphaMultiplier = alphaMultiplier;
    gRenderer.pushSceneUBO(ubo);
}

JNIEXPORT void JNICALL
Java_com_example_game_engine_VulkanBridge_nativeSetPushConstants(
    JNIEnv* env, jobject /*thiz*/, jfloatArray mvpArr,
    jfloat ax, jfloat ay, jfloat az, jfloat aw,
    jfloat bx, jfloat by, jfloat bz, jfloat bw) {
    PushConstantData pc{};
    env->GetFloatArrayRegion(mvpArr, 0, 16, pc.mvp);
    pc.vecA[0] = ax; pc.vecA[1] = ay; pc.vecA[2] = az; pc.vecA[3] = aw;
    pc.vecB[0] = bx; pc.vecB[1] = by; pc.vecB[2] = bz; pc.vecB[3] = bw;
    gRenderer.setPushConstants(pc);
}

JNIEXPORT void JNICALL
Java_com_example_game_engine_VulkanBridge_nativeDrawChunk(
    JNIEnv* /*env*/, jobject /*thiz*/, jint chunkX, jint chunkZ, jboolean translucent) {
    gRenderer.drawChunk(chunkX, chunkZ, translucent == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_example_game_engine_VulkanBridge_nativeDrawStatic(
    JNIEnv* /*env*/, jobject /*thiz*/, jint staticId, jint vertexCount) {
    gRenderer.drawStatic(staticId, vertexCount);
}

JNIEXPORT void JNICALL
Java_com_example_game_engine_VulkanBridge_nativeDrawDynamicDirect(
    JNIEnv* env, jobject /*thiz*/, jobject directFloatBuffer, jint floatCount, jint vertexCount) {
    const float* ptr = directFloatBuffer
        ? reinterpret_cast<const float*>(env->GetDirectBufferAddress(directFloatBuffer))
        : nullptr;
    gRenderer.drawDynamicVertices(ptr, floatCount, vertexCount);
}

JNIEXPORT void JNICALL
Java_com_example_game_engine_VulkanBridge_nativeEndFrame(JNIEnv* /*env*/, jobject /*thiz*/) {
    gRenderer.endFrame();
}

}
