cmake_minimum_required(VERSION 3.22.1)
project(virus_inference LANGUAGES C CXX)

include(FetchContent)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_VULKAN ON CACHE BOOL "" FORCE)
set(GGML_OPENCL ON CACHE BOOL "" FORCE)
set(GGML_OPENCL_USE_ADRENO_KERNELS ON CACHE BOOL "" FORCE)
set(GGML_OPENCL_EMBED_KERNELS ON CACHE BOOL "" FORCE)
set(GGML_OPENCL_USE_ADRENO_BIN_KERNELS OFF CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI ON CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

# Keep the debug APK debuggable while optimizing native inference.
set(CMAKE_C_FLAGS_DEBUG "-O3 -DNDEBUG" CACHE STRING "" FORCE)
set(CMAKE_CXX_FLAGS_DEBUG "-O3 -DNDEBUG" CACHE STRING "" FORCE)

FetchContent_Declare(
    llama_cpp
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
    GIT_TAG 2a9fb59e7bac6e5c4d24c21bd2919214801cc7c5
    GIT_SHALLOW FALSE
)
# Vulkan C++ headers are staged in the Android NDK sysroot by CI.
set(Vulkan_INCLUDE_DIR "$ENV{VULKAN_INCLUDE_DIR}")
set(Vulkan_LIBRARY "$ENV{VULKAN_LIBRARY}")
set(Vulkan_GLSLC_EXECUTABLE "$ENV{VULKAN_GLSLC_EXECUTABLE}" CACHE FILEPATH "" FORCE)
if(NOT EXISTS "${Vulkan_INCLUDE_DIR}/vulkan/vulkan.hpp")
    message(FATAL_ERROR "Vulkan-Hpp header not found: ${Vulkan_INCLUDE_DIR}/vulkan/vulkan.hpp")
endif()
include_directories(BEFORE "${Vulkan_INCLUDE_DIR}")
find_package(Vulkan REQUIRED)

FetchContent_MakeAvailable(llama_cpp)

add_library(virus_inference SHARED virus_inference.cpp)
find_library(log-lib log)
target_link_libraries(virus_inference PRIVATE llama ${log-lib})
target_compile_features(virus_inference PRIVATE cxx_std_17)
