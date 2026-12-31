# VIRUS AI for Android — experimental local inference

This native Android project is separate from the Virus Studio PWA. It uses Kotlin, Jetpack Compose, Room, and a JNI bridge to a pinned llama.cpp revision.

## Current implementation
- Local-first Android application shell and VIRUS personality.
- Room-backed conversation history with AES-256-GCM encryption using an Android Keystore key.
- GGUF model import through Android's Storage Access Framework into app-private storage.
- llama.cpp native inference for arm64-v8a.
- Experimental OpenCL and Vulkan backends are enabled together in the GPU test branch; eight GPU layers are requested.
- CPU backend remains compiled as a fallback, but actual runtime placement/offload must be verified from device logs.
- Inference journal and diagnostic ZIP export omit prompts and generated responses.
- Thermal monitoring uses Android's thermal API where available and battery temperature as a separate proxy.

## Build
Use JDK 17, Android SDK 35, NDK 27.2.12479018, and CMake 3.22.1. The experimental GitHub Actions workflow stages Khronos OpenCL and Vulkan headers, builds the Android OpenCL ICD loader, and assembles a debug APK.

## Verification limits
A successful CI build proves compilation and APK packaging only. It does not prove installation, driver initialization, GPU layer offload, or successful inference on a physical device. Those require an on-device test and captured diagnostics.

The verified CPU release branch and the Termux Adreno benchmark stand are maintained separately from this experimental Android backend.
