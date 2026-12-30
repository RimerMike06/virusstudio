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
set(GGML_VULKAN OFF CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI ON CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

# Gradle's assembleDebug sets CMAKE_BUILD_TYPE=Debug. Keep the APK variant
# debuggable, but compile the native inference stack with optimized flags.
set(CMAKE_C_FLAGS_DEBUG "-O3 -DNDEBUG" CACHE STRING "" FORCE)
set(CMAKE_CXX_FLAGS_DEBUG "-O3 -DNDEBUG" CACHE STRING "" FORCE)

# CPU-only optimized build: Vulkan is intentionally disabled until runtime testing.
# KleidiAI is enabled as a backend option; runtime activation is verified from
# llama_print_system_info() in logcat, not assumed from this CMake flag.

FetchContent_Declare(
    llama_cpp
    GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
    GIT_TAG v1.2.0
    GIT_SHALLOW TRUE
)
FetchContent_MakeAvailable(llama_cpp)

add_library(virus_inference SHARED virus_inference.cpp)
find_library(log-lib log)
target_link_libraries(virus_inference PRIVATE llama ${log-lib})
target_compile_features(virus_inference PRIVATE cxx_std_17)
