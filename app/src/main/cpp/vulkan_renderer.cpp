#include "vulkan_renderer.h"
#include "shaders_spv.h"

#include <android/log.h>
#include <algorithm>
#include <cstring>

#define LOG_TAG "NovaCraftVulkan"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

constexpr uint32_t kDefaultClearUboAlign(uint32_t size, VkDeviceSize align) {
    VkDeviceSize a = align > 0 ? align : 1;
    return static_cast<uint32_t>(((size + a - 1) / a) * a);
}

} // namespace

VulkanRenderer::~VulkanRenderer() {
    shutdown();
}

bool VulkanRenderer::isSupported() {
    std::lock_guard<std::mutex> lock(mutex_);
    return ensureInstanceAndDevice();
}

std::string VulkanRenderer::getDeviceInfo() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureInstanceAndDevice()) return "Vulkan Unavailable";
    return vkVersionString_ + " (" + gpuName_ + ")";
}

bool VulkanRenderer::ensureInstanceAndDevice() {
    if (deviceInitialized_) return true;

    uint32_t apiVersion = VK_API_VERSION_1_0;
    auto enumInstVer = reinterpret_cast<PFN_vkEnumerateInstanceVersion>(
        vkGetInstanceProcAddr(nullptr, "vkEnumerateInstanceVersion"));
    if (enumInstVer) {
        enumInstVer(&apiVersion);
    }

    VkApplicationInfo appInfo{};
    appInfo.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
    appInfo.pApplicationName = "NovaCraft";
    appInfo.applicationVersion = VK_MAKE_VERSION(1, 0, 0);
    appInfo.pEngineName = "NovaCraftVK";
    appInfo.engineVersion = VK_MAKE_VERSION(1, 0, 0);
    appInfo.apiVersion = VK_API_VERSION_1_0;

    const char* extensions[] = {
        VK_KHR_SURFACE_EXTENSION_NAME,
        VK_KHR_ANDROID_SURFACE_EXTENSION_NAME
    };

    VkInstanceCreateInfo instInfo{};
    instInfo.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
    instInfo.pApplicationInfo = &appInfo;
    instInfo.enabledExtensionCount = 2;
    instInfo.ppEnabledExtensionNames = extensions;

    if (vkCreateInstance(&instInfo, nullptr, &instance_) != VK_SUCCESS) {
        LOGE("vkCreateInstance failed");
        return false;
    }

    uint32_t deviceCount = 0;
    if (vkEnumeratePhysicalDevices(instance_, &deviceCount, nullptr) != VK_SUCCESS || deviceCount == 0) {
        LOGE("No Vulkan physical devices found");
        vkDestroyInstance(instance_, nullptr);
        instance_ = VK_NULL_HANDLE;
        return false;
    }

    std::vector<VkPhysicalDevice> devices(deviceCount);
    if (vkEnumeratePhysicalDevices(instance_, &deviceCount, devices.data()) != VK_SUCCESS) {
        LOGE("vkEnumeratePhysicalDevices list failed");
        vkDestroyInstance(instance_, nullptr);
        instance_ = VK_NULL_HANDLE;
        return false;
    }

    VkPhysicalDevice chosen = VK_NULL_HANDLE;
    uint32_t chosenQueueFamily = 0;
    int bestScore = -1;

    for (VkPhysicalDevice pd : devices) {
        uint32_t extCount = 0;
        if (vkEnumerateDeviceExtensionProperties(pd, nullptr, &extCount, nullptr) != VK_SUCCESS || extCount == 0) {
            continue;
        }
        std::vector<VkExtensionProperties> exts(extCount);
        vkEnumerateDeviceExtensionProperties(pd, nullptr, &extCount, exts.data());
        bool hasSwapchain = false;
        for (const auto& ext : exts) {
            if (std::strcmp(ext.extensionName, VK_KHR_SWAPCHAIN_EXTENSION_NAME) == 0) {
                hasSwapchain = true;
                break;
            }
        }
        if (!hasSwapchain) continue;

        uint32_t qCount = 0;
        vkGetPhysicalDeviceQueueFamilyProperties(pd, &qCount, nullptr);
        if (qCount == 0) continue;
        std::vector<VkQueueFamilyProperties> qProps(qCount);
        vkGetPhysicalDeviceQueueFamilyProperties(pd, &qCount, qProps.data());

        int graphicsIdx = -1;
        for (uint32_t i = 0; i < qCount; ++i) {
            if (qProps[i].queueFlags & VK_QUEUE_GRAPHICS_BIT) {
                graphicsIdx = static_cast<int>(i);
                break;
            }
        }
        if (graphicsIdx < 0) continue;

        VkPhysicalDeviceProperties props{};
        vkGetPhysicalDeviceProperties(pd, &props);
        if (props.limits.maxUniformBufferRange < sizeof(SceneUBOData)) continue;

        int score = 0;
        switch (props.deviceType) {
            case VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU: score = 4; break;
            case VK_PHYSICAL_DEVICE_TYPE_INTEGRATED_GPU: score = 3; break;
            case VK_PHYSICAL_DEVICE_TYPE_VIRTUAL_GPU: score = 2; break;
            case VK_PHYSICAL_DEVICE_TYPE_CPU: score = 1; break;
            default: score = 1; break;
        }
        if (score > bestScore) {
            bestScore = score;
            chosen = pd;
            chosenQueueFamily = static_cast<uint32_t>(graphicsIdx);
        }
    }

    if (chosen == VK_NULL_HANDLE) {
        LOGE("No compatible Vulkan GPU with graphics queue and swapchain support found");
        vkDestroyInstance(instance_, nullptr);
        instance_ = VK_NULL_HANDLE;
        return false;
    }

    physicalDevice_ = chosen;
    graphicsQueueFamily_ = chosenQueueFamily;

    VkPhysicalDeviceProperties props{};
    vkGetPhysicalDeviceProperties(physicalDevice_, &props);
    minUboAlign_ = std::max<VkDeviceSize>(props.limits.minUniformBufferOffsetAlignment, 16);
    gpuName_ = props.deviceName;
    uint32_t v = props.apiVersion;
    vkVersionString_ = "Vulkan " + std::to_string(VK_VERSION_MAJOR(v)) + "." + std::to_string(VK_VERSION_MINOR(v));

    VkPhysicalDeviceFeatures supportedFeatures{};
    vkGetPhysicalDeviceFeatures(physicalDevice_, &supportedFeatures);
    wideLinesSupported_ = (supportedFeatures.wideLines == VK_TRUE);

    VkPhysicalDeviceFeatures enabledFeatures{};
    if (wideLinesSupported_) {
        enabledFeatures.wideLines = VK_TRUE;
    }

    float queuePriority = 1.0f;
    VkDeviceQueueCreateInfo queueInfo{};
    queueInfo.sType = VK_STRUCTURE_TYPE_DEVICE_QUEUE_CREATE_INFO;
    queueInfo.queueFamilyIndex = graphicsQueueFamily_;
    queueInfo.queueCount = 1;
    queueInfo.pQueuePriorities = &queuePriority;

    const char* deviceExts[] = { VK_KHR_SWAPCHAIN_EXTENSION_NAME };
    VkDeviceCreateInfo devInfo{};
    devInfo.sType = VK_STRUCTURE_TYPE_DEVICE_CREATE_INFO;
    devInfo.queueCreateInfoCount = 1;
    devInfo.pQueueCreateInfos = &queueInfo;
    devInfo.enabledExtensionCount = 1;
    devInfo.ppEnabledExtensionNames = deviceExts;
    devInfo.pEnabledFeatures = &enabledFeatures;

    if (vkCreateDevice(physicalDevice_, &devInfo, nullptr, &device_) != VK_SUCCESS) {
        LOGE("vkCreateDevice failed");
        cleanupDeviceResources();
        return false;
    }

    vkGetDeviceQueue(device_, graphicsQueueFamily_, 0, &graphicsQueue_);

    VkCommandPoolCreateInfo poolInfo{};
    poolInfo.sType = VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO;
    poolInfo.flags = VK_COMMAND_POOL_CREATE_TRANSIENT_BIT;
    poolInfo.queueFamilyIndex = graphicsQueueFamily_;
    if (vkCreateCommandPool(device_, &poolInfo, nullptr, &uploadCmdPool_) != VK_SUCCESS) {
        LOGE("vkCreateCommandPool upload failed");
        cleanupDeviceResources();
        return false;
    }

    if (!createDescriptorLayoutsAndPool() || !createFrameResources()) {
        LOGE("Vulkan descriptor/frame resource creation failed");
        cleanupDeviceResources();
        return false;
    }

    deviceInitialized_ = true;
    LOGI("Vulkan initialized: %s (%s)", vkVersionString_.c_str(), gpuName_.c_str());
    return true;
}

bool VulkanRenderer::createDescriptorLayoutsAndPool() {
    VkDescriptorSetLayoutBinding uboBinding{};
    uboBinding.binding = 0;
    uboBinding.descriptorType = VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC;
    uboBinding.descriptorCount = 1;
    uboBinding.stageFlags = VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT;

    VkDescriptorSetLayoutCreateInfo uboLayoutInfo{};
    uboLayoutInfo.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO;
    uboLayoutInfo.bindingCount = 1;
    uboLayoutInfo.pBindings = &uboBinding;
    if (vkCreateDescriptorSetLayout(device_, &uboLayoutInfo, nullptr, &uboSetLayout_) != VK_SUCCESS) {
        return false;
    }

    VkDescriptorSetLayoutBinding texBinding{};
    texBinding.binding = 0;
    texBinding.descriptorType = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
    texBinding.descriptorCount = 1;
    texBinding.stageFlags = VK_SHADER_STAGE_FRAGMENT_BIT;

    VkDescriptorSetLayoutCreateInfo texLayoutInfo{};
    texLayoutInfo.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO;
    texLayoutInfo.bindingCount = 1;
    texLayoutInfo.pBindings = &texBinding;
    if (vkCreateDescriptorSetLayout(device_, &texLayoutInfo, nullptr, &texSetLayout_) != VK_SUCCESS) {
        return false;
    }

    VkDescriptorSetLayout setLayouts[] = { uboSetLayout_, texSetLayout_ };
    VkPushConstantRange pcRange{};
    pcRange.stageFlags = VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT;
    pcRange.offset = 0;
    pcRange.size = sizeof(PushConstantData);

    VkPipelineLayoutCreateInfo plInfo{};
    plInfo.sType = VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO;
    plInfo.setLayoutCount = 2;
    plInfo.pSetLayouts = setLayouts;
    plInfo.pushConstantRangeCount = 1;
    plInfo.pPushConstantRanges = &pcRange;
    if (vkCreatePipelineLayout(device_, &plInfo, nullptr, &pipelineLayout_) != VK_SUCCESS) {
        return false;
    }

    VkDescriptorPoolSize poolSizes[2] = {};
    poolSizes[0].type = VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC;
    poolSizes[0].descriptorCount = 8;
    poolSizes[1].type = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
    poolSizes[1].descriptorCount = 16;

    VkDescriptorPoolCreateInfo poolInfo{};
    poolInfo.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO;
    poolInfo.maxSets = 24;
    poolInfo.poolSizeCount = 2;
    poolInfo.pPoolSizes = poolSizes;
    if (vkCreateDescriptorPool(device_, &poolInfo, nullptr, &descriptorPool_) != VK_SUCCESS) {
        return false;
    }

    VkSamplerCreateInfo samplerInfo{};
    samplerInfo.sType = VK_STRUCTURE_TYPE_SAMPLER_CREATE_INFO;
    samplerInfo.magFilter = VK_FILTER_NEAREST;
    samplerInfo.minFilter = VK_FILTER_NEAREST;
    samplerInfo.mipmapMode = VK_SAMPLER_MIPMAP_MODE_NEAREST;
    samplerInfo.addressModeU = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
    samplerInfo.addressModeV = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
    samplerInfo.addressModeW = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
    samplerInfo.maxLod = 0.0f;
    if (vkCreateSampler(device_, &samplerInfo, nullptr, &nearestSampler_) != VK_SUCCESS) {
        return false;
    }

    return true;
}

bool VulkanRenderer::createFrameResources() {
    for (int i = 0; i < MAX_FRAMES_IN_FLIGHT; ++i) {
        FrameData& f = frames_[i];

        VkCommandPoolCreateInfo poolInfo{};
        poolInfo.sType = VK_STRUCTURE_TYPE_COMMAND_POOL_CREATE_INFO;
        poolInfo.flags = VK_COMMAND_POOL_CREATE_TRANSIENT_BIT;
        poolInfo.queueFamilyIndex = graphicsQueueFamily_;
        if (vkCreateCommandPool(device_, &poolInfo, nullptr, &f.cmdPool) != VK_SUCCESS) return false;

        VkCommandBufferAllocateInfo allocInfo{};
        allocInfo.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO;
        allocInfo.commandPool = f.cmdPool;
        allocInfo.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
        allocInfo.commandBufferCount = 1;
        if (vkAllocateCommandBuffers(device_, &allocInfo, &f.cmd) != VK_SUCCESS) return false;

        VkSemaphoreCreateInfo semInfo{VK_STRUCTURE_TYPE_SEMAPHORE_CREATE_INFO};
        VkFenceCreateInfo fenceInfo{VK_STRUCTURE_TYPE_FENCE_CREATE_INFO};
        fenceInfo.flags = VK_FENCE_CREATE_SIGNALED_BIT;
        if (vkCreateSemaphore(device_, &semInfo, nullptr, &f.imageAvailable) != VK_SUCCESS ||
            vkCreateSemaphore(device_, &semInfo, nullptr, &f.renderFinished) != VK_SUCCESS ||
            vkCreateFence(device_, &fenceInfo, nullptr, &f.inFlight) != VK_SUCCESS) {
            return false;
        }

        if (!createBuffer(
                DYNAMIC_VB_SIZE,
                VK_BUFFER_USAGE_VERTEX_BUFFER_BIT,
                VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT,
                f.dynVB, f.dynVBMem)) {
            return false;
        }
        if (vkMapMemory(device_, f.dynVBMem, 0, DYNAMIC_VB_SIZE, 0, reinterpret_cast<void**>(&f.dynVBMapped)) != VK_SUCCESS) {
            return false;
        }

        if (!createBuffer(
                DYNAMIC_UBO_SIZE,
                VK_BUFFER_USAGE_UNIFORM_BUFFER_BIT,
                VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT,
                f.dynUBO, f.dynUBOMem)) {
            return false;
        }
        if (vkMapMemory(device_, f.dynUBOMem, 0, DYNAMIC_UBO_SIZE, 0, reinterpret_cast<void**>(&f.dynUBOMapped)) != VK_SUCCESS) {
            return false;
        }

        VkDescriptorSetAllocateInfo dsAlloc{};
        dsAlloc.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO;
        dsAlloc.descriptorPool = descriptorPool_;
        dsAlloc.descriptorSetCount = 1;
        dsAlloc.pSetLayouts = &uboSetLayout_;
        if (vkAllocateDescriptorSets(device_, &dsAlloc, &f.uboDescSet) != VK_SUCCESS) return false;

        VkDescriptorBufferInfo bufInfo{};
        bufInfo.buffer = f.dynUBO;
        bufInfo.offset = 0;
        bufInfo.range = sizeof(SceneUBOData);

        VkWriteDescriptorSet write{};
        write.sType = VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET;
        write.dstSet = f.uboDescSet;
        write.dstBinding = 0;
        write.descriptorCount = 1;
        write.descriptorType = VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER_DYNAMIC;
        write.pBufferInfo = &bufInfo;
        vkUpdateDescriptorSets(device_, 1, &write, 0, nullptr);
    }
    return true;
}

bool VulkanRenderer::initSurface(ANativeWindow* window, int width, int height) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!window) return false;
    if (!ensureInstanceAndDevice()) return false;

    if (surface_ != VK_NULL_HANDLE || swapchain_ != VK_NULL_HANDLE) {
        cleanupSwapchain();
        if (surface_ != VK_NULL_HANDLE) {
            vkDestroySurfaceKHR(instance_, surface_, nullptr);
            surface_ = VK_NULL_HANDLE;
        }
        if (window_) {
            ANativeWindow_release(window_);
            window_ = nullptr;
        }
        surfaceReady_ = false;
    }

    window_ = window;
    ANativeWindow_acquire(window_);

    VkAndroidSurfaceCreateInfoKHR surfInfo{};
    surfInfo.sType = VK_STRUCTURE_TYPE_ANDROID_SURFACE_CREATE_INFO_KHR;
    surfInfo.window = window_;
    if (vkCreateAndroidSurfaceKHR(instance_, &surfInfo, nullptr, &surface_) != VK_SUCCESS) {
        LOGE("vkCreateAndroidSurfaceKHR failed");
        ANativeWindow_release(window_);
        window_ = nullptr;
        return false;
    }

    VkBool32 presentSupport = VK_FALSE;
    if (vkGetPhysicalDeviceSurfaceSupportKHR(physicalDevice_, graphicsQueueFamily_, surface_, &presentSupport) != VK_SUCCESS ||
        !presentSupport) {
        LOGE("Surface does not support present on graphics queue");
        vkDestroySurfaceKHR(instance_, surface_, nullptr);
        surface_ = VK_NULL_HANDLE;
        ANativeWindow_release(window_);
        window_ = nullptr;
        return false;
    }

    if (!createSwapchainAndViews(width, height) ||
        !createRenderPassAndFramebuffers() ||
        !createPipelines()) {
        cleanupSwapchain();
        if (surface_ != VK_NULL_HANDLE) {
            vkDestroySurfaceKHR(instance_, surface_, nullptr);
            surface_ = VK_NULL_HANDLE;
        }
        if (window_) {
            ANativeWindow_release(window_);
            window_ = nullptr;
        }
        surfaceReady_ = false;
        return false;
    }

    surfaceReady_ = true;
    needsRecreate_ = false;
    return true;
}

bool VulkanRenderer::resize(int width, int height) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!deviceInitialized_ || surface_ == VK_NULL_HANDLE) return false;
    if (width <= 0 || height <= 0) return false;

    vkDeviceWaitIdle(device_);
    cleanupSwapchain();
    if (!createSwapchainAndViews(width, height) ||
        !createRenderPassAndFramebuffers() ||
        !createPipelines()) {
        surfaceReady_ = false;
        return false;
    }
    surfaceReady_ = true;
    needsRecreate_ = false;
    return true;
}

void VulkanRenderer::destroySurface() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (device_ != VK_NULL_HANDLE) {
        vkDeviceWaitIdle(device_);
    }
    cleanupSwapchain();
    if (surface_ != VK_NULL_HANDLE) {
        vkDestroySurfaceKHR(instance_, surface_, nullptr);
        surface_ = VK_NULL_HANDLE;
    }
    if (window_) {
        ANativeWindow_release(window_);
        window_ = nullptr;
    }
    surfaceReady_ = false;
}

void VulkanRenderer::cleanupDeviceResources() {
    if (device_ != VK_NULL_HANDLE) {
        vkDeviceWaitIdle(device_);

        for (auto& kv : opaqueChunks_) destroyMeshBuffer(kv.second);
        opaqueChunks_.clear();
        for (auto& kv : translucentChunks_) destroyMeshBuffer(kv.second);
        translucentChunks_.clear();
        for (auto& kv : staticMeshes_) destroyMeshBuffer(kv.second);
        staticMeshes_.clear();

        for (auto& kv : textures_) {
            if (kv.second.view) vkDestroyImageView(device_, kv.second.view, nullptr);
            if (kv.second.image) vkDestroyImage(device_, kv.second.image, nullptr);
            if (kv.second.memory) vkFreeMemory(device_, kv.second.memory, nullptr);
        }
        textures_.clear();

        for (int i = 0; i < MAX_FRAMES_IN_FLIGHT; ++i) {
            flushRetiredBuffers(i);
            FrameData& f = frames_[i];
            if (f.dynVBMapped) {
                vkUnmapMemory(device_, f.dynVBMem);
                f.dynVBMapped = nullptr;
            }
            if (f.dynVB) {
                vkDestroyBuffer(device_, f.dynVB, nullptr);
                f.dynVB = VK_NULL_HANDLE;
            }
            if (f.dynVBMem) {
                vkFreeMemory(device_, f.dynVBMem, nullptr);
                f.dynVBMem = VK_NULL_HANDLE;
            }
            if (f.dynUBOMapped) {
                vkUnmapMemory(device_, f.dynUBOMem);
                f.dynUBOMapped = nullptr;
            }
            if (f.dynUBO) {
                vkDestroyBuffer(device_, f.dynUBO, nullptr);
                f.dynUBO = VK_NULL_HANDLE;
            }
            if (f.dynUBOMem) {
                vkFreeMemory(device_, f.dynUBOMem, nullptr);
                f.dynUBOMem = VK_NULL_HANDLE;
            }
            if (f.imageAvailable) {
                vkDestroySemaphore(device_, f.imageAvailable, nullptr);
                f.imageAvailable = VK_NULL_HANDLE;
            }
            if (f.renderFinished) {
                vkDestroySemaphore(device_, f.renderFinished, nullptr);
                f.renderFinished = VK_NULL_HANDLE;
            }
            if (f.inFlight) {
                vkDestroyFence(device_, f.inFlight, nullptr);
                f.inFlight = VK_NULL_HANDLE;
            }
            if (f.cmdPool) {
                vkDestroyCommandPool(device_, f.cmdPool, nullptr);
                f.cmdPool = VK_NULL_HANDLE;
            }
            f.cmd = VK_NULL_HANDLE;
            f.uboDescSet = VK_NULL_HANDLE;
        }

        if (uploadCmdPool_) {
            vkDestroyCommandPool(device_, uploadCmdPool_, nullptr);
            uploadCmdPool_ = VK_NULL_HANDLE;
        }
        if (nearestSampler_) {
            vkDestroySampler(device_, nearestSampler_, nullptr);
            nearestSampler_ = VK_NULL_HANDLE;
        }
        if (descriptorPool_) {
            vkDestroyDescriptorPool(device_, descriptorPool_, nullptr);
            descriptorPool_ = VK_NULL_HANDLE;
        }
        if (pipelineLayout_) {
            vkDestroyPipelineLayout(device_, pipelineLayout_, nullptr);
            pipelineLayout_ = VK_NULL_HANDLE;
        }
        if (uboSetLayout_) {
            vkDestroyDescriptorSetLayout(device_, uboSetLayout_, nullptr);
            uboSetLayout_ = VK_NULL_HANDLE;
        }
        if (texSetLayout_) {
            vkDestroyDescriptorSetLayout(device_, texSetLayout_, nullptr);
            texSetLayout_ = VK_NULL_HANDLE;
        }

        vkDestroyDevice(device_, nullptr);
        device_ = VK_NULL_HANDLE;
    }
    if (instance_ != VK_NULL_HANDLE) {
        vkDestroyInstance(instance_, nullptr);
        instance_ = VK_NULL_HANDLE;
    }
    physicalDevice_ = VK_NULL_HANDLE;
    graphicsQueue_ = VK_NULL_HANDLE;
    deviceInitialized_ = false;
}

void VulkanRenderer::shutdown() {
    destroySurface();
    std::lock_guard<std::mutex> lock(mutex_);
    cleanupDeviceResources();
}

bool VulkanRenderer::createSwapchainAndViews(int width, int height) {
    VkSurfaceCapabilitiesKHR caps{};
    if (vkGetPhysicalDeviceSurfaceCapabilitiesKHR(physicalDevice_, surface_, &caps) != VK_SUCCESS) {
        LOGE("vkGetPhysicalDeviceSurfaceCapabilitiesKHR failed");
        return false;
    }

    uint32_t fmtCount = 0;
    if (vkGetPhysicalDeviceSurfaceFormatsKHR(physicalDevice_, surface_, &fmtCount, nullptr) != VK_SUCCESS ||
        fmtCount == 0) {
        LOGE("No surface formats supported");
        return false;
    }
    std::vector<VkSurfaceFormatKHR> formats(fmtCount);
    if (vkGetPhysicalDeviceSurfaceFormatsKHR(physicalDevice_, surface_, &fmtCount, formats.data()) != VK_SUCCESS ||
        fmtCount == 0) {
        return false;
    }

    VkSurfaceFormatKHR chosenFmt = formats[0];
    for (const auto& f : formats) {
        if (f.format == VK_FORMAT_R8G8B8A8_UNORM || f.format == VK_FORMAT_B8G8R8A8_UNORM) {
            chosenFmt = f;
            break;
        }
    }
    swapchainFormat_ = chosenFmt.format;

    if (caps.currentExtent.width != UINT32_MAX &&
        caps.currentExtent.width > 0 &&
        caps.currentExtent.height > 0) {
        swapchainExtent_ = caps.currentExtent;
    } else {
        uint32_t minW = std::max<uint32_t>(1, caps.minImageExtent.width);
        uint32_t maxW = std::max<uint32_t>(minW, caps.maxImageExtent.width);
        uint32_t minH = std::max<uint32_t>(1, caps.minImageExtent.height);
        uint32_t maxH = std::max<uint32_t>(minH, caps.maxImageExtent.height);
        swapchainExtent_.width = std::clamp(static_cast<uint32_t>(std::max(1, width)), minW, maxW);
        swapchainExtent_.height = std::clamp(static_cast<uint32_t>(std::max(1, height)), minH, maxH);
    }

    uint32_t imageCount = std::max<uint32_t>(1, caps.minImageCount) + 1;
    if (caps.maxImageCount > 0 && imageCount > caps.maxImageCount) {
        imageCount = caps.maxImageCount;
    }

    VkCompositeAlphaFlagBitsKHR compositeAlpha = VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR;
    const VkCompositeAlphaFlagBitsKHR alphaCandidates[] = {
        VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR,
        VK_COMPOSITE_ALPHA_INHERIT_BIT_KHR,
        VK_COMPOSITE_ALPHA_PRE_MULTIPLIED_BIT_KHR,
        VK_COMPOSITE_ALPHA_POST_MULTIPLIED_BIT_KHR
    };
    for (auto cand : alphaCandidates) {
        if (caps.supportedCompositeAlpha & cand) {
            compositeAlpha = cand;
            break;
        }
    }

    VkSurfaceTransformFlagBitsKHR preTransform =
        (caps.supportedTransforms & VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR)
            ? VK_SURFACE_TRANSFORM_IDENTITY_BIT_KHR
            : caps.currentTransform;

    VkPresentModeKHR presentMode = VK_PRESENT_MODE_FIFO_KHR;
    uint32_t pmCount = 0;
    if (vkGetPhysicalDeviceSurfacePresentModesKHR(physicalDevice_, surface_, &pmCount, nullptr) == VK_SUCCESS && pmCount > 0) {
        std::vector<VkPresentModeKHR> modes(pmCount);
        if (vkGetPhysicalDeviceSurfacePresentModesKHR(physicalDevice_, surface_, &pmCount, modes.data()) == VK_SUCCESS) {
            bool hasFifo = false;
            for (auto m : modes) {
                if (m == VK_PRESENT_MODE_FIFO_KHR) {
                    hasFifo = true;
                    break;
                }
            }
            if (!hasFifo && !modes.empty()) presentMode = modes[0];
        }
    }

    VkSwapchainCreateInfoKHR scInfo{};
    scInfo.sType = VK_STRUCTURE_TYPE_SWAPCHAIN_CREATE_INFO_KHR;
    scInfo.surface = surface_;
    scInfo.minImageCount = imageCount;
    scInfo.imageFormat = chosenFmt.format;
    scInfo.imageColorSpace = chosenFmt.colorSpace;
    scInfo.imageExtent = swapchainExtent_;
    scInfo.imageArrayLayers = 1;
    scInfo.imageUsage = VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT;
    scInfo.imageSharingMode = VK_SHARING_MODE_EXCLUSIVE;
    scInfo.preTransform = preTransform;
    scInfo.compositeAlpha = compositeAlpha;
    scInfo.presentMode = presentMode;
    scInfo.clipped = VK_TRUE;

    if (vkCreateSwapchainKHR(device_, &scInfo, nullptr, &swapchain_) != VK_SUCCESS) {
        LOGE("vkCreateSwapchainKHR failed");
        return false;
    }

    uint32_t scImgCount = 0;
    if (vkGetSwapchainImagesKHR(device_, swapchain_, &scImgCount, nullptr) != VK_SUCCESS || scImgCount == 0) {
        return false;
    }
    swapchainImages_.resize(scImgCount);
    if (vkGetSwapchainImagesKHR(device_, swapchain_, &scImgCount, swapchainImages_.data()) != VK_SUCCESS) {
        return false;
    }

    swapchainImageViews_.resize(scImgCount);
    for (uint32_t i = 0; i < scImgCount; ++i) {
        VkImageViewCreateInfo viewInfo{};
        viewInfo.sType = VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO;
        viewInfo.image = swapchainImages_[i];
        viewInfo.viewType = VK_IMAGE_VIEW_TYPE_2D;
        viewInfo.format = swapchainFormat_;
        viewInfo.subresourceRange.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT;
        viewInfo.subresourceRange.levelCount = 1;
        viewInfo.subresourceRange.layerCount = 1;
        if (vkCreateImageView(device_, &viewInfo, nullptr, &swapchainImageViews_[i]) != VK_SUCCESS) {
            return false;
        }
    }

    // Choose depth format
    VkFormat candidates[] = {
        VK_FORMAT_D24_UNORM_S8_UINT,
        VK_FORMAT_D32_SFLOAT,
        VK_FORMAT_D16_UNORM
    };
    depthFormat_ = VK_FORMAT_UNDEFINED;
    for (VkFormat fmt : candidates) {
        VkFormatProperties fp{};
        vkGetPhysicalDeviceFormatProperties(physicalDevice_, fmt, &fp);
        if (fp.optimalTilingFeatures & VK_FORMAT_FEATURE_DEPTH_STENCIL_ATTACHMENT_BIT) {
            depthFormat_ = fmt;
            break;
        }
    }
    if (depthFormat_ == VK_FORMAT_UNDEFINED) {
        LOGE("No supported depth format found");
        return false;
    }

    VkImageCreateInfo depthImgInfo{};
    depthImgInfo.sType = VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO;
    depthImgInfo.imageType = VK_IMAGE_TYPE_2D;
    depthImgInfo.format = depthFormat_;
    depthImgInfo.extent = {swapchainExtent_.width, swapchainExtent_.height, 1};
    depthImgInfo.mipLevels = 1;
    depthImgInfo.arrayLayers = 1;
    depthImgInfo.samples = VK_SAMPLE_COUNT_1_BIT;
    depthImgInfo.tiling = VK_IMAGE_TILING_OPTIMAL;
    depthImgInfo.usage = VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT;
    if (vkCreateImage(device_, &depthImgInfo, nullptr, &depthImage_) != VK_SUCCESS) return false;

    VkMemoryRequirements memReq{};
    vkGetImageMemoryRequirements(device_, depthImage_, &memReq);
    uint32_t memType = findMemoryType(memReq.memoryTypeBits, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
    if (memType == UINT32_MAX) return false;

    VkMemoryAllocateInfo allocInfo{};
    allocInfo.sType = VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO;
    allocInfo.allocationSize = memReq.size;
    allocInfo.memoryTypeIndex = memType;
    if (vkAllocateMemory(device_, &allocInfo, nullptr, &depthMemory_) != VK_SUCCESS) return false;
    if (vkBindImageMemory(device_, depthImage_, depthMemory_, 0) != VK_SUCCESS) return false;

    VkImageViewCreateInfo dViewInfo{};
    dViewInfo.sType = VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO;
    dViewInfo.image = depthImage_;
    dViewInfo.viewType = VK_IMAGE_VIEW_TYPE_2D;
    dViewInfo.format = depthFormat_;
    dViewInfo.subresourceRange.aspectMask = VK_IMAGE_ASPECT_DEPTH_BIT;
    dViewInfo.subresourceRange.levelCount = 1;
    dViewInfo.subresourceRange.layerCount = 1;
    if (vkCreateImageView(device_, &dViewInfo, nullptr, &depthImageView_) != VK_SUCCESS) return false;

    return true;
}

bool VulkanRenderer::createRenderPassAndFramebuffers() {
    VkAttachmentDescription attachments[2] = {};
    attachments[0].format = swapchainFormat_;
    attachments[0].samples = VK_SAMPLE_COUNT_1_BIT;
    attachments[0].loadOp = VK_ATTACHMENT_LOAD_OP_CLEAR;
    attachments[0].storeOp = VK_ATTACHMENT_STORE_OP_STORE;
    attachments[0].stencilLoadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
    attachments[0].stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
    attachments[0].initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    attachments[0].finalLayout = VK_IMAGE_LAYOUT_PRESENT_SRC_KHR;

    attachments[1].format = depthFormat_;
    attachments[1].samples = VK_SAMPLE_COUNT_1_BIT;
    attachments[1].loadOp = VK_ATTACHMENT_LOAD_OP_CLEAR;
    attachments[1].storeOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
    attachments[1].stencilLoadOp = VK_ATTACHMENT_LOAD_OP_DONT_CARE;
    attachments[1].stencilStoreOp = VK_ATTACHMENT_STORE_OP_DONT_CARE;
    attachments[1].initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    attachments[1].finalLayout = VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL;

    VkAttachmentReference colorRef{0, VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL};
    VkAttachmentReference depthRef{1, VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL};

    VkSubpassDescription subpass{};
    subpass.pipelineBindPoint = VK_PIPELINE_BIND_POINT_GRAPHICS;
    subpass.colorAttachmentCount = 1;
    subpass.pColorAttachments = &colorRef;
    subpass.pDepthStencilAttachment = &depthRef;

    VkSubpassDependency dep{};
    dep.srcSubpass = VK_SUBPASS_EXTERNAL;
    dep.dstSubpass = 0;
    dep.srcStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT;
    dep.dstStageMask = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT;
    dep.dstAccessMask = VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT;

    VkRenderPassCreateInfo rpInfo{};
    rpInfo.sType = VK_STRUCTURE_TYPE_RENDER_PASS_CREATE_INFO;
    rpInfo.attachmentCount = 2;
    rpInfo.pAttachments = attachments;
    rpInfo.subpassCount = 1;
    rpInfo.pSubpasses = &subpass;
    rpInfo.dependencyCount = 1;
    rpInfo.pDependencies = &dep;
    if (vkCreateRenderPass(device_, &rpInfo, nullptr, &renderPass_) != VK_SUCCESS) return false;

    framebuffers_.resize(swapchainImageViews_.size());
    for (size_t i = 0; i < swapchainImageViews_.size(); ++i) {
        VkImageView fbViews[2] = {swapchainImageViews_[i], depthImageView_};
        VkFramebufferCreateInfo fbInfo{};
        fbInfo.sType = VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO;
        fbInfo.renderPass = renderPass_;
        fbInfo.attachmentCount = 2;
        fbInfo.pAttachments = fbViews;
        fbInfo.width = swapchainExtent_.width;
        fbInfo.height = swapchainExtent_.height;
        fbInfo.layers = 1;
        if (vkCreateFramebuffer(device_, &fbInfo, nullptr, &framebuffers_[i]) != VK_SUCCESS) {
            return false;
        }
    }
    return true;
}

bool VulkanRenderer::createPipelines() {
    VkShaderModule voxelVert = createShaderModule(voxel_vert_spv, sizeof(voxel_vert_spv));
    VkShaderModule entityVert = createShaderModule(entity_vert_spv, sizeof(entity_vert_spv));
    VkShaderModule voxelFrag = createShaderModule(voxel_frag_spv, sizeof(voxel_frag_spv));
    VkShaderModule skyColVert = createShaderModule(sky_color_vert_spv, sizeof(sky_color_vert_spv));
    VkShaderModule skyColFrag = createShaderModule(sky_color_frag_spv, sizeof(sky_color_frag_spv));
    VkShaderModule skyTexVert = createShaderModule(sky_tex_vert_spv, sizeof(sky_tex_vert_spv));
    VkShaderModule skyTexFrag = createShaderModule(sky_tex_frag_spv, sizeof(sky_tex_frag_spv));
    VkShaderModule wfVert = createShaderModule(wireframe_vert_spv, sizeof(wireframe_vert_spv));
    VkShaderModule wfFrag = createShaderModule(wireframe_frag_spv, sizeof(wireframe_frag_spv));

    auto makePipe = [&](PipelineKind kind,
                        VkShaderModule vs, VkShaderModule fs,
                        uint32_t stride,
                        const std::vector<VkVertexInputAttributeDescription>& attribs,
                        VkPrimitiveTopology topology,
                        bool depthWrite,
                        bool blend,
                        bool dynamicLineWidth) -> bool {
        VkPipelineShaderStageCreateInfo stages[2] = {};
        stages[0].sType = VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO;
        stages[0].stage = VK_SHADER_STAGE_VERTEX_BIT;
        stages[0].module = vs;
        stages[0].pName = "main";
        stages[1].sType = VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO;
        stages[1].stage = VK_SHADER_STAGE_FRAGMENT_BIT;
        stages[1].module = fs;
        stages[1].pName = "main";

        VkVertexInputBindingDescription binding{0, stride, VK_VERTEX_INPUT_RATE_VERTEX};
        VkPipelineVertexInputStateCreateInfo viInfo{};
        viInfo.sType = VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO;
        viInfo.vertexBindingDescriptionCount = 1;
        viInfo.pVertexBindingDescriptions = &binding;
        viInfo.vertexAttributeDescriptionCount = static_cast<uint32_t>(attribs.size());
        viInfo.pVertexAttributeDescriptions = attribs.data();

        VkPipelineInputAssemblyStateCreateInfo iaInfo{};
        iaInfo.sType = VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO;
        iaInfo.topology = topology;

        VkPipelineViewportStateCreateInfo vpInfo{};
        vpInfo.sType = VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO;
        vpInfo.viewportCount = 1;
        vpInfo.scissorCount = 1;

        VkPipelineRasterizationStateCreateInfo rsInfo{};
        rsInfo.sType = VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO;
        rsInfo.polygonMode = VK_POLYGON_MODE_FILL;
        rsInfo.cullMode = VK_CULL_MODE_NONE;
        rsInfo.frontFace = VK_FRONT_FACE_COUNTER_CLOCKWISE;
        rsInfo.lineWidth = 1.0f;

        VkPipelineMultisampleStateCreateInfo msInfo{};
        msInfo.sType = VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO;
        msInfo.rasterizationSamples = VK_SAMPLE_COUNT_1_BIT;

        VkPipelineDepthStencilStateCreateInfo dsInfo{};
        dsInfo.sType = VK_STRUCTURE_TYPE_PIPELINE_DEPTH_STENCIL_STATE_CREATE_INFO;
        dsInfo.depthTestEnable = VK_TRUE;
        dsInfo.depthWriteEnable = depthWrite ? VK_TRUE : VK_FALSE;
        dsInfo.depthCompareOp = VK_COMPARE_OP_LESS_OR_EQUAL;

        VkPipelineColorBlendAttachmentState cbAtt{};
        cbAtt.colorWriteMask = VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT |
                               VK_COLOR_COMPONENT_B_BIT | VK_COLOR_COMPONENT_A_BIT;
        cbAtt.blendEnable = blend ? VK_TRUE : VK_FALSE;
        cbAtt.srcColorBlendFactor = VK_BLEND_FACTOR_SRC_ALPHA;
        cbAtt.dstColorBlendFactor = VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA;
        cbAtt.colorBlendOp = VK_BLEND_OP_ADD;
        cbAtt.srcAlphaBlendFactor = VK_BLEND_FACTOR_ONE;
        cbAtt.dstAlphaBlendFactor = VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA;
        cbAtt.alphaBlendOp = VK_BLEND_OP_ADD;

        VkPipelineColorBlendStateCreateInfo cbInfo{};
        cbInfo.sType = VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO;
        cbInfo.attachmentCount = 1;
        cbInfo.pAttachments = &cbAtt;

        std::vector<VkDynamicState> dynStates = { VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR };
        if (dynamicLineWidth) dynStates.push_back(VK_DYNAMIC_STATE_LINE_WIDTH);
        VkPipelineDynamicStateCreateInfo dynInfo{};
        dynInfo.sType = VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO;
        dynInfo.dynamicStateCount = static_cast<uint32_t>(dynStates.size());
        dynInfo.pDynamicStates = dynStates.data();

        VkGraphicsPipelineCreateInfo pInfo{};
        pInfo.sType = VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO;
        pInfo.stageCount = 2;
        pInfo.pStages = stages;
        pInfo.pVertexInputState = &viInfo;
        pInfo.pInputAssemblyState = &iaInfo;
        pInfo.pViewportState = &vpInfo;
        pInfo.pRasterizationState = &rsInfo;
        pInfo.pMultisampleState = &msInfo;
        pInfo.pDepthStencilState = &dsInfo;
        pInfo.pColorBlendState = &cbInfo;
        pInfo.pDynamicState = &dynInfo;
        pInfo.layout = pipelineLayout_;
        pInfo.renderPass = renderPass_;

        return vkCreateGraphicsPipelines(device_, VK_NULL_HANDLE, 1, &pInfo, nullptr, &pipelines_[kind]) == VK_SUCCESS;
    };

    std::vector<VkVertexInputAttributeDescription> voxelAttribs = {
        {0, 0, VK_FORMAT_R32G32B32_SFLOAT, 0},
        {1, 0, VK_FORMAT_R32G32B32_SFLOAT, 12},
        {2, 0, VK_FORMAT_R32G32_SFLOAT, 24},
        {3, 0, VK_FORMAT_R32_SFLOAT, 32},
        {4, 0, VK_FORMAT_R32G32_SFLOAT, 36}
    };
    std::vector<VkVertexInputAttributeDescription> entityAttribs = {
        {0, 0, VK_FORMAT_R32G32B32_SFLOAT, 0},
        {1, 0, VK_FORMAT_R32G32B32_SFLOAT, 12},
        {2, 0, VK_FORMAT_R32G32_SFLOAT, 24},
        {3, 0, VK_FORMAT_R32_SFLOAT, 32}
    };
    std::vector<VkVertexInputAttributeDescription> skyColAttribs = {
        {0, 0, VK_FORMAT_R32G32B32_SFLOAT, 0},
        {1, 0, VK_FORMAT_R32G32B32A32_SFLOAT, 12}
    };
    std::vector<VkVertexInputAttributeDescription> skyTexAttribs = {
        {0, 0, VK_FORMAT_R32G32B32_SFLOAT, 0},
        {1, 0, VK_FORMAT_R32G32_SFLOAT, 12}
    };
    std::vector<VkVertexInputAttributeDescription> wfAttribs = {
        {0, 0, VK_FORMAT_R32G32B32_SFLOAT, 0}
    };

    bool ok = true;
    ok = ok && makePipe(PIPE_VOXEL_OPAQUE, voxelVert, voxelFrag, 44, voxelAttribs, VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST, true, false, false);
    ok = ok && makePipe(PIPE_VOXEL_TRANSLUCENT, voxelVert, voxelFrag, 44, voxelAttribs, VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST, true, true, false);
    ok = ok && makePipe(PIPE_ENTITY_OPAQUE, entityVert, voxelFrag, 36, entityAttribs, VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST, true, false, false);
    ok = ok && makePipe(PIPE_ENTITY_TRANSLUCENT, entityVert, voxelFrag, 36, entityAttribs, VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST, true, true, false);
    ok = ok && makePipe(PIPE_SKY_COLOR_NO_DEPTH_WRITE, skyColVert, skyColFrag, 28, skyColAttribs, VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST, false, true, false);
    ok = ok && makePipe(PIPE_CLOUDS_COLOR, skyColVert, skyColFrag, 28, skyColAttribs, VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST, false, true, false);
    ok = ok && makePipe(PIPE_SKY_TEX, skyTexVert, skyTexFrag, 20, skyTexAttribs, VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST, false, true, false);
    ok = ok && makePipe(PIPE_WIREFRAME, wfVert, wfFrag, 12, wfAttribs, VK_PRIMITIVE_TOPOLOGY_LINE_LIST, true, true, true);

    vkDestroyShaderModule(device_, voxelVert, nullptr);
    vkDestroyShaderModule(device_, entityVert, nullptr);
    vkDestroyShaderModule(device_, voxelFrag, nullptr);
    vkDestroyShaderModule(device_, skyColVert, nullptr);
    vkDestroyShaderModule(device_, skyColFrag, nullptr);
    vkDestroyShaderModule(device_, skyTexVert, nullptr);
    vkDestroyShaderModule(device_, skyTexFrag, nullptr);
    vkDestroyShaderModule(device_, wfVert, nullptr);
    vkDestroyShaderModule(device_, wfFrag, nullptr);

    return ok;
}

void VulkanRenderer::cleanupSwapchain() {
    if (device_ == VK_NULL_HANDLE) return;

    for (int i = 0; i < PIPE_COUNT; ++i) {
        if (pipelines_[i]) {
            vkDestroyPipeline(device_, pipelines_[i], nullptr);
            pipelines_[i] = VK_NULL_HANDLE;
        }
    }
    for (auto fb : framebuffers_) {
        if (fb) vkDestroyFramebuffer(device_, fb, nullptr);
    }
    framebuffers_.clear();

    if (renderPass_) {
        vkDestroyRenderPass(device_, renderPass_, nullptr);
        renderPass_ = VK_NULL_HANDLE;
    }
    if (depthImageView_) {
        vkDestroyImageView(device_, depthImageView_, nullptr);
        depthImageView_ = VK_NULL_HANDLE;
    }
    if (depthImage_) {
        vkDestroyImage(device_, depthImage_, nullptr);
        depthImage_ = VK_NULL_HANDLE;
    }
    if (depthMemory_) {
        vkFreeMemory(device_, depthMemory_, nullptr);
        depthMemory_ = VK_NULL_HANDLE;
    }
    for (auto iv : swapchainImageViews_) {
        if (iv) vkDestroyImageView(device_, iv, nullptr);
    }
    swapchainImageViews_.clear();
    swapchainImages_.clear();

    if (swapchain_) {
        vkDestroySwapchainKHR(device_, swapchain_, nullptr);
        swapchain_ = VK_NULL_HANDLE;
    }
}

bool VulkanRenderer::uploadTextureRGBA(int slot, const uint8_t* pixels, int width, int height) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!ensureInstanceAndDevice() || !pixels || width <= 0 || height <= 0) return false;

    VkDeviceSize imageSize = static_cast<VkDeviceSize>(width) * height * 4;
    VkBuffer stagingBuf = VK_NULL_HANDLE;
    VkDeviceMemory stagingMem = VK_NULL_HANDLE;
    if (!createBuffer(
            imageSize,
            VK_BUFFER_USAGE_TRANSFER_SRC_BIT,
            VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT,
            stagingBuf, stagingMem)) {
        return false;
    }

    void* mapped = nullptr;
    if (vkMapMemory(device_, stagingMem, 0, imageSize, 0, &mapped) != VK_SUCCESS || !mapped) {
        vkDestroyBuffer(device_, stagingBuf, nullptr);
        vkFreeMemory(device_, stagingMem, nullptr);
        return false;
    }
    memcpy(mapped, pixels, static_cast<size_t>(imageSize));
    vkUnmapMemory(device_, stagingMem);

    VkDescriptorSet existingDescSet = VK_NULL_HANDLE;
    auto it = textures_.find(slot);
    if (it != textures_.end()) {
        vkDeviceWaitIdle(device_);
        existingDescSet = it->second.descSet;
        if (it->second.view) vkDestroyImageView(device_, it->second.view, nullptr);
        if (it->second.image) vkDestroyImage(device_, it->second.image, nullptr);
        if (it->second.memory) vkFreeMemory(device_, it->second.memory, nullptr);
        textures_.erase(it);
    }

    TextureResource tex{};
    tex.descSet = existingDescSet;
    tex.width = static_cast<uint32_t>(width);
    tex.height = static_cast<uint32_t>(height);

    VkImageCreateInfo imgInfo{};
    imgInfo.sType = VK_STRUCTURE_TYPE_IMAGE_CREATE_INFO;
    imgInfo.imageType = VK_IMAGE_TYPE_2D;
    imgInfo.format = VK_FORMAT_R8G8B8A8_UNORM;
    imgInfo.extent = {tex.width, tex.height, 1};
    imgInfo.mipLevels = 1;
    imgInfo.arrayLayers = 1;
    imgInfo.samples = VK_SAMPLE_COUNT_1_BIT;
    imgInfo.tiling = VK_IMAGE_TILING_OPTIMAL;
    imgInfo.usage = VK_IMAGE_USAGE_TRANSFER_DST_BIT | VK_IMAGE_USAGE_SAMPLED_BIT;
    imgInfo.initialLayout = VK_IMAGE_LAYOUT_UNDEFINED;

    if (vkCreateImage(device_, &imgInfo, nullptr, &tex.image) != VK_SUCCESS) {
        vkDestroyBuffer(device_, stagingBuf, nullptr);
        vkFreeMemory(device_, stagingMem, nullptr);
        return false;
    }

    VkMemoryRequirements memReq{};
    vkGetImageMemoryRequirements(device_, tex.image, &memReq);
    uint32_t memType = findMemoryType(memReq.memoryTypeBits, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
    VkMemoryAllocateInfo allocInfo{};
    allocInfo.sType = VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO;
    allocInfo.allocationSize = memReq.size;
    allocInfo.memoryTypeIndex = memType;
    if (memType == UINT32_MAX ||
        vkAllocateMemory(device_, &allocInfo, nullptr, &tex.memory) != VK_SUCCESS ||
        vkBindImageMemory(device_, tex.image, tex.memory, 0) != VK_SUCCESS) {
        if (tex.memory) vkFreeMemory(device_, tex.memory, nullptr);
        vkDestroyImage(device_, tex.image, nullptr);
        vkDestroyBuffer(device_, stagingBuf, nullptr);
        vkFreeMemory(device_, stagingMem, nullptr);
        return false;
    }

    VkCommandBuffer cmd = beginOneTimeCommand();
    if (cmd == VK_NULL_HANDLE) {
        vkFreeMemory(device_, tex.memory, nullptr);
        vkDestroyImage(device_, tex.image, nullptr);
        vkDestroyBuffer(device_, stagingBuf, nullptr);
        vkFreeMemory(device_, stagingMem, nullptr);
        return false;
    }

    VkImageMemoryBarrier barrier1{};
    barrier1.sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER;
    barrier1.oldLayout = VK_IMAGE_LAYOUT_UNDEFINED;
    barrier1.newLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
    barrier1.srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
    barrier1.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
    barrier1.image = tex.image;
    barrier1.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    barrier1.dstAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
    vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, VK_PIPELINE_STAGE_TRANSFER_BIT,
                         0, 0, nullptr, 0, nullptr, 1, &barrier1);

    VkBufferImageCopy region{};
    region.imageSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 0, 1};
    region.imageExtent = {tex.width, tex.height, 1};
    vkCmdCopyBufferToImage(cmd, stagingBuf, tex.image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &region);

    VkImageMemoryBarrier barrier2 = barrier1;
    barrier2.oldLayout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
    barrier2.newLayout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
    barrier2.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
    barrier2.dstAccessMask = VK_ACCESS_SHADER_READ_BIT;
    vkCmdPipelineBarrier(cmd, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT,
                         0, 0, nullptr, 0, nullptr, 1, &barrier2);

    endOneTimeCommand(cmd);

    vkDestroyBuffer(device_, stagingBuf, nullptr);
    vkFreeMemory(device_, stagingMem, nullptr);

    VkImageViewCreateInfo viewInfo{};
    viewInfo.sType = VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO;
    viewInfo.image = tex.image;
    viewInfo.viewType = VK_IMAGE_VIEW_TYPE_2D;
    viewInfo.format = VK_FORMAT_R8G8B8A8_UNORM;
    viewInfo.subresourceRange = {VK_IMAGE_ASPECT_COLOR_BIT, 0, 1, 0, 1};
    if (vkCreateImageView(device_, &viewInfo, nullptr, &tex.view) != VK_SUCCESS) {
        vkFreeMemory(device_, tex.memory, nullptr);
        vkDestroyImage(device_, tex.image, nullptr);
        return false;
    }

    if (tex.descSet == VK_NULL_HANDLE) {
        VkDescriptorSetAllocateInfo dsAlloc{};
        dsAlloc.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO;
        dsAlloc.descriptorPool = descriptorPool_;
        dsAlloc.descriptorSetCount = 1;
        dsAlloc.pSetLayouts = &texSetLayout_;
        if (vkAllocateDescriptorSets(device_, &dsAlloc, &tex.descSet) != VK_SUCCESS) {
            vkDestroyImageView(device_, tex.view, nullptr);
            vkFreeMemory(device_, tex.memory, nullptr);
            vkDestroyImage(device_, tex.image, nullptr);
            return false;
        }
    }

    VkDescriptorImageInfo imgDesc{};
    imgDesc.sampler = nearestSampler_;
    imgDesc.imageView = tex.view;
    imgDesc.imageLayout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;

    VkWriteDescriptorSet write{};
    write.sType = VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET;
    write.dstSet = tex.descSet;
    write.dstBinding = 0;
    write.descriptorCount = 1;
    write.descriptorType = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
    write.pImageInfo = &imgDesc;
    vkUpdateDescriptorSets(device_, 1, &write, 0, nullptr);

    textures_[slot] = tex;
    return true;
}

bool VulkanRenderer::hasChunkMeshVersion(int chunkX, int chunkZ, bool translucent, uint32_t version) {
    std::lock_guard<std::mutex> lock(mutex_);
    auto& map = translucent ? translucentChunks_ : opaqueChunks_;
    auto it = map.find(chunkKey(chunkX, chunkZ));
    return it != map.end() && it->second.version == version;
}

void VulkanRenderer::uploadChunkMesh(int chunkX, int chunkZ, bool translucent, uint32_t version,
                                     const float* data, int floatCount) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!deviceInitialized_) return;

    uint64_t key = chunkKey(chunkX, chunkZ);
    auto& map = translucent ? translucentChunks_ : opaqueChunks_;
    auto it = map.find(key);
    if (it != map.end()) {
        frames_[currentFrame_].retiredBuffers.push_back(it->second);
        map.erase(it);
    }

    if (!data || floatCount <= 0) {
        MeshBuffer empty{};
        empty.version = version;
        map[key] = empty;
        return;
    }

    MeshBuffer mb{};
    mb.version = version;
    mb.vertexCount = static_cast<uint32_t>(floatCount / 11);
    VkDeviceSize byteSize = static_cast<VkDeviceSize>(floatCount) * sizeof(float);

    if (createBuffer(
            byteSize,
            VK_BUFFER_USAGE_VERTEX_BUFFER_BIT,
            VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT,
            mb.buffer, mb.memory)) {
        void* mapped = nullptr;
        if (vkMapMemory(device_, mb.memory, 0, byteSize, 0, &mapped) == VK_SUCCESS && mapped) {
            memcpy(mapped, data, static_cast<size_t>(byteSize));
            vkUnmapMemory(device_, mb.memory);
            map[key] = mb;
        } else {
            destroyMeshBuffer(mb);
        }
    }
}

void VulkanRenderer::clearChunkMeshes() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!deviceInitialized_) return;
    vkDeviceWaitIdle(device_);
    for (auto& kv : opaqueChunks_) destroyMeshBuffer(kv.second);
    opaqueChunks_.clear();
    for (auto& kv : translucentChunks_) destroyMeshBuffer(kv.second);
    translucentChunks_.clear();
}

void VulkanRenderer::uploadStaticMesh(int staticId, const float* data, int floatCount) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!deviceInitialized_) return;
    auto it = staticMeshes_.find(staticId);
    if (it != staticMeshes_.end()) {
        frames_[currentFrame_].retiredBuffers.push_back(it->second);
        staticMeshes_.erase(it);
    }
    if (!data || floatCount <= 0) return;

    MeshBuffer mb{};
    VkDeviceSize byteSize = static_cast<VkDeviceSize>(floatCount) * sizeof(float);
    if (createBuffer(
            byteSize,
            VK_BUFFER_USAGE_VERTEX_BUFFER_BIT,
            VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT,
            mb.buffer, mb.memory)) {
        void* mapped = nullptr;
        if (vkMapMemory(device_, mb.memory, 0, byteSize, 0, &mapped) == VK_SUCCESS && mapped) {
            memcpy(mapped, data, static_cast<size_t>(byteSize));
            vkUnmapMemory(device_, mb.memory);
            staticMeshes_[staticId] = mb;
        } else {
            destroyMeshBuffer(mb);
        }
    }
}

bool VulkanRenderer::beginFrame(float clearR, float clearG, float clearB) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!surfaceReady_ || swapchain_ == VK_NULL_HANDLE ||
        swapchainExtent_.width == 0 || swapchainExtent_.height == 0) {
        return false;
    }

    if (needsRecreate_) {
        vkDeviceWaitIdle(device_);
        cleanupSwapchain();
        if (!createSwapchainAndViews(static_cast<int>(swapchainExtent_.width), static_cast<int>(swapchainExtent_.height)) ||
            !createRenderPassAndFramebuffers() ||
            !createPipelines()) {
            surfaceReady_ = false;
            return false;
        }
        needsRecreate_ = false;
    }

    FrameData& f = frames_[currentFrame_];
    vkWaitForFences(device_, 1, &f.inFlight, VK_TRUE, UINT64_MAX);
    flushRetiredBuffers(currentFrame_);

    VkResult res = vkAcquireNextImageKHR(device_, swapchain_, UINT64_MAX, f.imageAvailable, VK_NULL_HANDLE, &currentImageIndex_);
    if (res == VK_ERROR_OUT_OF_DATE_KHR) {
        vkDeviceWaitIdle(device_);
        cleanupSwapchain();
        if (!createSwapchainAndViews(static_cast<int>(swapchainExtent_.width), static_cast<int>(swapchainExtent_.height)) ||
            !createRenderPassAndFramebuffers() ||
            !createPipelines()) {
            surfaceReady_ = false;
            return false;
        }
        res = vkAcquireNextImageKHR(device_, swapchain_, UINT64_MAX, f.imageAvailable, VK_NULL_HANDLE, &currentImageIndex_);
    }
    if (res == VK_ERROR_SURFACE_LOST_KHR) {
        surfaceReady_ = false;
        return false;
    }
    if ((res != VK_SUCCESS && res != VK_SUBOPTIMAL_KHR) || currentImageIndex_ >= framebuffers_.size()) {
        return false;
    }

    vkResetFences(device_, 1, &f.inFlight);
    vkResetCommandPool(device_, f.cmdPool, 0);

    f.dynVBOffset = 0;
    f.dynUBOOffset = 0;
    boundPipeline_ = -1;
    boundTexture_ = -1;
    currentUboOffset_ = 0;

    VkCommandBufferBeginInfo beginInfo{};
    beginInfo.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO;
    beginInfo.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
    if (vkBeginCommandBuffer(f.cmd, &beginInfo) != VK_SUCCESS) {
        return false;
    }

    VkClearValue clearValues[2] = {};
    clearValues[0].color = {{clearR, clearG, clearB, 1.0f}};
    clearValues[1].depthStencil = {1.0f, 0};

    VkRenderPassBeginInfo rpBegin{};
    rpBegin.sType = VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO;
    rpBegin.renderPass = renderPass_;
    rpBegin.framebuffer = framebuffers_[currentImageIndex_];
    rpBegin.renderArea = {{0, 0}, swapchainExtent_};
    rpBegin.clearValueCount = 2;
    rpBegin.pClearValues = clearValues;
    vkCmdBeginRenderPass(f.cmd, &rpBegin, VK_SUBPASS_CONTENTS_INLINE);

    VkViewport vp{};
    vp.x = 0.0f;
    vp.y = 0.0f;
    vp.width = static_cast<float>(swapchainExtent_.width);
    vp.height = static_cast<float>(swapchainExtent_.height);
    vp.minDepth = 0.0f;
    vp.maxDepth = 1.0f;
    vkCmdSetViewport(f.cmd, 0, 1, &vp);

    VkRect2D scissor{{0, 0}, swapchainExtent_};
    vkCmdSetScissor(f.cmd, 0, 1, &scissor);

    frameActive_ = true;
    return true;
}

void VulkanRenderer::clearDepth() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!frameActive_) return;
    VkClearAttachment clearAtt{};
    clearAtt.aspectMask = VK_IMAGE_ASPECT_DEPTH_BIT;
    clearAtt.clearValue.depthStencil = {1.0f, 0};
    VkClearRect rect{};
    rect.rect = {{0, 0}, swapchainExtent_};
    rect.layerCount = 1;
    vkCmdClearAttachments(frames_[currentFrame_].cmd, 1, &clearAtt, 1, &rect);
}

void VulkanRenderer::bindPipeline(PipelineKind kind) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!frameActive_ || kind < 0 || kind >= PIPE_COUNT) return;
    if (boundPipeline_ == kind) return;
    FrameData& f = frames_[currentFrame_];
    vkCmdBindPipeline(f.cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipelines_[kind]);
    if (kind == PIPE_WIREFRAME) {
        vkCmdSetLineWidth(f.cmd, wideLinesSupported_ ? 3.0f : 1.0f);
    }
    boundPipeline_ = kind;
}

void VulkanRenderer::bindTexture(int slot) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!frameActive_) return;
    if (boundTexture_ == slot) return;
    auto it = textures_.find(slot);
    if (it == textures_.end() || it->second.descSet == VK_NULL_HANDLE) return;
    FrameData& f = frames_[currentFrame_];
    vkCmdBindDescriptorSets(f.cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipelineLayout_,
                            1, 1, &it->second.descSet, 0, nullptr);
    boundTexture_ = slot;
}

uint32_t VulkanRenderer::pushSceneUBO(const SceneUBOData& ubo) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!frameActive_) return 0;
    FrameData& f = frames_[currentFrame_];
    uint32_t alignedSize = kDefaultClearUboAlign(sizeof(SceneUBOData), minUboAlign_);
    if (f.dynUBOOffset + alignedSize > DYNAMIC_UBO_SIZE) {
        return currentUboOffset_;
    }
    uint32_t offset = static_cast<uint32_t>(f.dynUBOOffset);
    memcpy(f.dynUBOMapped + offset, &ubo, sizeof(SceneUBOData));
    f.dynUBOOffset += alignedSize;
    currentUboOffset_ = offset;

    vkCmdBindDescriptorSets(f.cmd, VK_PIPELINE_BIND_POINT_GRAPHICS, pipelineLayout_,
                            0, 1, &f.uboDescSet, 1, &offset);
    return offset;
}

void VulkanRenderer::setPushConstants(const PushConstantData& pc) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!frameActive_) return;
    vkCmdPushConstants(frames_[currentFrame_].cmd, pipelineLayout_,
                       VK_SHADER_STAGE_VERTEX_BIT | VK_SHADER_STAGE_FRAGMENT_BIT,
                       0, sizeof(PushConstantData), &pc);
}

void VulkanRenderer::drawChunk(int chunkX, int chunkZ, bool translucent) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!frameActive_) return;
    auto& map = translucent ? translucentChunks_ : opaqueChunks_;
    auto it = map.find(chunkKey(chunkX, chunkZ));
    if (it == map.end() || it->second.buffer == VK_NULL_HANDLE || it->second.vertexCount == 0) return;

    VkDeviceSize offset = 0;
    VkCommandBuffer cmd = frames_[currentFrame_].cmd;
    vkCmdBindVertexBuffers(cmd, 0, 1, &it->second.buffer, &offset);
    vkCmdDraw(cmd, it->second.vertexCount, 1, 0, 0);
}

void VulkanRenderer::drawStatic(int staticId, int vertexCount) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!frameActive_ || vertexCount <= 0) return;
    auto it = staticMeshes_.find(staticId);
    if (it == staticMeshes_.end() || it->second.buffer == VK_NULL_HANDLE) return;

    VkDeviceSize offset = 0;
    VkCommandBuffer cmd = frames_[currentFrame_].cmd;
    vkCmdBindVertexBuffers(cmd, 0, 1, &it->second.buffer, &offset);
    vkCmdDraw(cmd, static_cast<uint32_t>(vertexCount), 1, 0, 0);
}

void VulkanRenderer::drawDynamicVertices(const float* data, int floatCount, int vertexCount) {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!frameActive_ || !data || floatCount <= 0 || vertexCount <= 0) return;
    FrameData& f = frames_[currentFrame_];
    VkDeviceSize byteSize = static_cast<VkDeviceSize>(floatCount) * sizeof(float);
    VkDeviceSize alignedOffset = (f.dynVBOffset + 15) & ~static_cast<VkDeviceSize>(15);
    if (alignedOffset + byteSize > DYNAMIC_VB_SIZE) return;

    memcpy(f.dynVBMapped + alignedOffset, data, static_cast<size_t>(byteSize));
    f.dynVBOffset = alignedOffset + byteSize;

    vkCmdBindVertexBuffers(f.cmd, 0, 1, &f.dynVB, &alignedOffset);
    vkCmdDraw(f.cmd, static_cast<uint32_t>(vertexCount), 1, 0, 0);
}

void VulkanRenderer::endFrame() {
    std::lock_guard<std::mutex> lock(mutex_);
    if (!frameActive_) return;
    frameActive_ = false;

    FrameData& f = frames_[currentFrame_];
    vkCmdEndRenderPass(f.cmd);
    vkEndCommandBuffer(f.cmd);

    VkPipelineStageFlags waitStage = VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
    VkSubmitInfo submitInfo{};
    submitInfo.sType = VK_STRUCTURE_TYPE_SUBMIT_INFO;
    submitInfo.waitSemaphoreCount = 1;
    submitInfo.pWaitSemaphores = &f.imageAvailable;
    submitInfo.pWaitDstStageMask = &waitStage;
    submitInfo.commandBufferCount = 1;
    submitInfo.pCommandBuffers = &f.cmd;
    submitInfo.signalSemaphoreCount = 1;
    submitInfo.pSignalSemaphores = &f.renderFinished;

    if (vkQueueSubmit(graphicsQueue_, 1, &submitInfo, f.inFlight) != VK_SUCCESS) {
        needsRecreate_ = true;
        currentFrame_ = (currentFrame_ + 1) % MAX_FRAMES_IN_FLIGHT;
        return;
    }

    VkPresentInfoKHR presentInfo{};
    presentInfo.sType = VK_STRUCTURE_TYPE_PRESENT_INFO_KHR;
    presentInfo.waitSemaphoreCount = 1;
    presentInfo.pWaitSemaphores = &f.renderFinished;
    presentInfo.swapchainCount = 1;
    presentInfo.pSwapchains = &swapchain_;
    presentInfo.pImageIndices = &currentImageIndex_;

    VkResult res = vkQueuePresentKHR(graphicsQueue_, &presentInfo);
    if (res == VK_ERROR_SURFACE_LOST_KHR) {
        surfaceReady_ = false;
    } else if (res == VK_ERROR_OUT_OF_DATE_KHR || res == VK_SUBOPTIMAL_KHR) {
        needsRecreate_ = true;
    }

    currentFrame_ = (currentFrame_ + 1) % MAX_FRAMES_IN_FLIGHT;
}

uint32_t VulkanRenderer::findMemoryType(uint32_t typeFilter, VkMemoryPropertyFlags properties) {
    VkPhysicalDeviceMemoryProperties memProps{};
    vkGetPhysicalDeviceMemoryProperties(physicalDevice_, &memProps);
    for (uint32_t i = 0; i < memProps.memoryTypeCount; ++i) {
        if ((typeFilter & (1u << i)) &&
            (memProps.memoryTypes[i].propertyFlags & properties) == properties) {
            return i;
        }
    }
    if ((properties & VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT) == 0) {
        for (uint32_t i = 0; i < memProps.memoryTypeCount; ++i) {
            if (typeFilter & (1u << i)) {
                return i;
            }
        }
    }
    return UINT32_MAX;
}

bool VulkanRenderer::createBuffer(VkDeviceSize size, VkBufferUsageFlags usage,
                                  VkMemoryPropertyFlags props, VkBuffer& outBuf, VkDeviceMemory& outMem) {
    VkBufferCreateInfo bufInfo{};
    bufInfo.sType = VK_STRUCTURE_TYPE_BUFFER_CREATE_INFO;
    bufInfo.size = size;
    bufInfo.usage = usage;
    bufInfo.sharingMode = VK_SHARING_MODE_EXCLUSIVE;
    if (vkCreateBuffer(device_, &bufInfo, nullptr, &outBuf) != VK_SUCCESS) return false;

    VkMemoryRequirements memReq{};
    vkGetBufferMemoryRequirements(device_, outBuf, &memReq);

    uint32_t memType = findMemoryType(memReq.memoryTypeBits, props);
    if (memType == UINT32_MAX) {
        vkDestroyBuffer(device_, outBuf, nullptr);
        outBuf = VK_NULL_HANDLE;
        return false;
    }

    VkMemoryAllocateInfo allocInfo{};
    allocInfo.sType = VK_STRUCTURE_TYPE_MEMORY_ALLOCATE_INFO;
    allocInfo.allocationSize = memReq.size;
    allocInfo.memoryTypeIndex = memType;
    if (vkAllocateMemory(device_, &allocInfo, nullptr, &outMem) != VK_SUCCESS) {
        vkDestroyBuffer(device_, outBuf, nullptr);
        outBuf = VK_NULL_HANDLE;
        return false;
    }
    if (vkBindBufferMemory(device_, outBuf, outMem, 0) != VK_SUCCESS) {
        vkFreeMemory(device_, outMem, nullptr);
        outMem = VK_NULL_HANDLE;
        vkDestroyBuffer(device_, outBuf, nullptr);
        outBuf = VK_NULL_HANDLE;
        return false;
    }
    return true;
}

void VulkanRenderer::destroyMeshBuffer(MeshBuffer& mb) {
    if (mb.buffer != VK_NULL_HANDLE) {
        vkDestroyBuffer(device_, mb.buffer, nullptr);
        mb.buffer = VK_NULL_HANDLE;
    }
    if (mb.memory != VK_NULL_HANDLE) {
        vkFreeMemory(device_, mb.memory, nullptr);
        mb.memory = VK_NULL_HANDLE;
    }
}

void VulkanRenderer::flushRetiredBuffers(int frameIdx) {
    auto& list = frames_[frameIdx].retiredBuffers;
    for (auto& mb : list) {
        destroyMeshBuffer(mb);
    }
    list.clear();
}

VkCommandBuffer VulkanRenderer::beginOneTimeCommand() {
    VkCommandBufferAllocateInfo allocInfo{};
    allocInfo.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_ALLOCATE_INFO;
    allocInfo.commandPool = uploadCmdPool_;
    allocInfo.level = VK_COMMAND_BUFFER_LEVEL_PRIMARY;
    allocInfo.commandBufferCount = 1;

    VkCommandBuffer cmd = VK_NULL_HANDLE;
    vkAllocateCommandBuffers(device_, &allocInfo, &cmd);

    VkCommandBufferBeginInfo beginInfo{};
    beginInfo.sType = VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO;
    beginInfo.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
    vkBeginCommandBuffer(cmd, &beginInfo);
    return cmd;
}

void VulkanRenderer::endOneTimeCommand(VkCommandBuffer cmd) {
    vkEndCommandBuffer(cmd);
    VkSubmitInfo submitInfo{};
    submitInfo.sType = VK_STRUCTURE_TYPE_SUBMIT_INFO;
    submitInfo.commandBufferCount = 1;
    submitInfo.pCommandBuffers = &cmd;
    vkQueueSubmit(graphicsQueue_, 1, &submitInfo, VK_NULL_HANDLE);
    vkQueueWaitIdle(graphicsQueue_);
    vkFreeCommandBuffers(device_, uploadCmdPool_, 1, &cmd);
}

VkShaderModule VulkanRenderer::createShaderModule(const uint32_t* code, size_t sizeBytes) {
    VkShaderModuleCreateInfo info{};
    info.sType = VK_STRUCTURE_TYPE_SHADER_MODULE_CREATE_INFO;
    info.codeSize = sizeBytes;
    info.pCode = code;
    VkShaderModule mod = VK_NULL_HANDLE;
    vkCreateShaderModule(device_, &info, nullptr, &mod);
    return mod;
}
