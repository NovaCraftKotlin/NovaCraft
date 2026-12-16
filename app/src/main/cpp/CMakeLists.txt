cmake_minimum_required(VERSION 3.22.1)
project(novacraft_vk LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(novacraft_vk SHARED
    vulkan_renderer.cpp
    vulkan_jni.cpp
)

target_compile_definitions(novacraft_vk PRIVATE VK_USE_PLATFORM_ANDROID_KHR)

find_library(VULKAN_LIB vulkan)
find_library(ANDROID_LIB android)
find_library(LOG_LIB log)

target_link_libraries(novacraft_vk
    ${VULKAN_LIB}
    ${ANDROID_LIB}
    ${LOG_LIB}
)
