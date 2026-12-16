#pragma once

#include <android/native_window.h>
#include <vulkan/vulkan.h>
#include <vulkan/vulkan_android.h>

#include <cstdint>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

struct SceneUBOData {
    float camPos[3];
    float skyIntensity;
    float sunColor[3];
    float fogStart;
    float ambColor[3];
    float fogEnd;
    float fogColor[3];
    float alphaMultiplier;
};

struct PushConstantData {
    float mvp[16];
    float vecA[4]; // sunDir or tint/color
    float vecB[4]; // overrideLight(skyL, blkL) or extra
};

struct MeshBuffer {
    uint32_t version = 0;
    uint32_t vertexCount = 0;
    VkBuffer buffer = VK_NULL_HANDLE;
    VkDeviceMemory memory = VK_NULL_HANDLE;
};

struct TextureResource {
    VkImage image = VK_NULL_HANDLE;
    VkDeviceMemory memory = VK_NULL_HANDLE;
    VkImageView view = VK_NULL_HANDLE;
    VkDescriptorSet descSet = VK_NULL_HANDLE;
    uint32_t width = 0;
    uint32_t height = 0;
};

enum PipelineKind {
    PIPE_VOXEL_OPAQUE = 0,
    PIPE_VOXEL_TRANSLUCENT = 1,
    PIPE_ENTITY_OPAQUE = 2,
    PIPE_ENTITY_TRANSLUCENT = 3,
    PIPE_SKY_COLOR_NO_DEPTH_WRITE = 4,
    PIPE_CLOUDS_COLOR = 5,
    PIPE_SKY_TEX = 6,
    PIPE_WIREFRAME = 7,
    PIPE_COUNT = 8
};

class VulkanRenderer {
public:
    VulkanRenderer() = default;
    ~VulkanRenderer();

    bool isSupported();
    std::string getDeviceInfo();

    bool initSurface(ANativeWindow* window, int width, int height);
    bool resize(int width, int height);
    void destroySurface();
    void shutdown();

    bool uploadTextureRGBA(int slot, const uint8_t* pixels, int width, int height);
    void uploadChunkMesh(int chunkX, int chunkZ, bool translucent, uint32_t version, const float* data, int floatCount);
    bool hasChunkMeshVersion(int chunkX, int chunkZ, bool translucent, uint32_t version);
    void clearChunkMeshes();

    void uploadStaticMesh(int staticId, const float* data, int floatCount);

    bool beginFrame(float clearR, float clearG, float clearB);
    void clearDepth();
    void bindPipeline(PipelineKind kind);
    void bindTexture(int slot);
    uint32_t pushSceneUBO(const SceneUBOData& ubo);
    void setPushConstants(const PushConstantData& pc);

    void drawChunk(int chunkX, int chunkZ, bool translucent);
    void drawStatic(int staticId, int vertexCount);
    void drawDynamicVertices(const float* data, int floatCount, int vertexCount);

    void endFrame();

private:
    static constexpr int MAX_FRAMES_IN_FLIGHT = 2;
    static constexpr VkDeviceSize DYNAMIC_VB_SIZE = 6 * 1024 * 1024;
    static constexpr VkDeviceSize DYNAMIC_UBO_SIZE = 256 * 1024;

    std::mutex mutex_;

    bool deviceInitialized_ = false;
    bool surfaceReady_ = false;
    bool wideLinesSupported_ = false;

    VkInstance instance_ = VK_NULL_HANDLE;
    VkPhysicalDevice physicalDevice_ = VK_NULL_HANDLE;
    VkDevice device_ = VK_NULL_HANDLE;
    uint32_t graphicsQueueFamily_ = 0;
    VkQueue graphicsQueue_ = VK_NULL_HANDLE;
    VkDeviceSize minUboAlign_ = 256;

    std::string gpuName_;
    std::string vkVersionString_;

    ANativeWindow* window_ = nullptr;
    VkSurfaceKHR surface_ = VK_NULL_HANDLE;
    VkSwapchainKHR swapchain_ = VK_NULL_HANDLE;
    VkFormat swapchainFormat_ = VK_FORMAT_R8G8B8A8_UNORM;
    VkFormat depthFormat_ = VK_FORMAT_D24_UNORM_S8_UINT;
    VkExtent2D swapchainExtent_ = {0, 0};

    std::vector<VkImage> swapchainImages_;
    std::vector<VkImageView> swapchainImageViews_;
    VkImage depthImage_ = VK_NULL_HANDLE;
    VkDeviceMemory depthMemory_ = VK_NULL_HANDLE;
    VkImageView depthImageView_ = VK_NULL_HANDLE;

    VkRenderPass renderPass_ = VK_NULL_HANDLE;
    std::vector<VkFramebuffer> framebuffers_;

    VkDescriptorSetLayout uboSetLayout_ = VK_NULL_HANDLE;
    VkDescriptorSetLayout texSetLayout_ = VK_NULL_HANDLE;
    VkPipelineLayout pipelineLayout_ = VK_NULL_HANDLE;
    VkDescriptorPool descriptorPool_ = VK_NULL_HANDLE;
    VkSampler nearestSampler_ = VK_NULL_HANDLE;

    VkPipeline pipelines_[PIPE_COUNT] = {};

    struct FrameData {
        VkCommandPool cmdPool = VK_NULL_HANDLE;
        VkCommandBuffer cmd = VK_NULL_HANDLE;
        VkSemaphore imageAvailable = VK_NULL_HANDLE;
        VkSemaphore renderFinished = VK_NULL_HANDLE;
        VkFence inFlight = VK_NULL_HANDLE;

        VkBuffer dynVB = VK_NULL_HANDLE;
        VkDeviceMemory dynVBMem = VK_NULL_HANDLE;
        uint8_t* dynVBMapped = nullptr;
        VkDeviceSize dynVBOffset = 0;

        VkBuffer dynUBO = VK_NULL_HANDLE;
        VkDeviceMemory dynUBOMem = VK_NULL_HANDLE;
        uint8_t* dynUBOMapped = nullptr;
        VkDeviceSize dynUBOOffset = 0;
        VkDescriptorSet uboDescSet = VK_NULL_HANDLE;

        std::vector<MeshBuffer> retiredBuffers;
    };

    FrameData frames_[MAX_FRAMES_IN_FLIGHT];
    int currentFrame_ = 0;
    uint32_t currentImageIndex_ = 0;
    bool frameActive_ = false;
    bool needsRecreate_ = false;

    int boundPipeline_ = -1;
    int boundTexture_ = -1;
    uint32_t currentUboOffset_ = 0;

    VkCommandPool uploadCmdPool_ = VK_NULL_HANDLE;

    std::unordered_map<int, TextureResource> textures_;
    std::unordered_map<uint64_t, MeshBuffer> opaqueChunks_;
    std::unordered_map<uint64_t, MeshBuffer> translucentChunks_;
    std::unordered_map<int, MeshBuffer> staticMeshes_;

    bool ensureInstanceAndDevice();
    bool createDescriptorLayoutsAndPool();
    bool createFrameResources();
    bool createSwapchainAndViews(int width, int height);
    bool createRenderPassAndFramebuffers();
    bool createPipelines();
    void cleanupSwapchain();
    void cleanupDeviceResources();

    uint32_t findMemoryType(uint32_t typeFilter, VkMemoryPropertyFlags properties);
    bool createBuffer(VkDeviceSize size, VkBufferUsageFlags usage, VkMemoryPropertyFlags props,
                      VkBuffer& outBuf, VkDeviceMemory& outMem);
    void destroyMeshBuffer(MeshBuffer& mb);
    void flushRetiredBuffers(int frameIdx);

    VkCommandBuffer beginOneTimeCommand();
    void endOneTimeCommand(VkCommandBuffer cmd);

    VkShaderModule createShaderModule(const uint32_t* code, size_t sizeBytes);
    static uint64_t chunkKey(int cx, int cz) {
        return (static_cast<uint64_t>(static_cast<uint32_t>(cx)) << 32) |
               static_cast<uint64_t>(static_cast<uint32_t>(cz));
    }
};
