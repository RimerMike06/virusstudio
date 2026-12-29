# VIRUS local inference — device profile and integration plan

## Target device
- ASUS ROG Phone 9
- Android 16
- 12 GB RAM
- 512 GB storage
- ABI target: arm64-v8a

## Runtime choice
Use upstream llama.cpp as the first local GGUF inference runtime. Its Android guide documents an Android Studio binding that reads GGUF metadata, loads a model from app-private storage, and streams generated tokens through Kotlin Flow. The portable NDK build targets arm64-v8a; KleidiAI can be enabled for compatible Arm CPUs. Runtime feature detection must remain enabled; do not globally force a CPU architecture.

## Initial model profile
Start with a 3B–4B instruct model in a quantized GGUF format (Q4_K_M or equivalent), with a conservative 4096-token context. Treat this as a starting benchmark, not a guarantee: actual RAM use depends on architecture, KV cache, context length, runtime buffers, and Android background load. Do not bundle weights in the APK.

## Model lifecycle requirements
1. User chooses a model and sees exact size, source, license, checksum, context/RAM estimate and storage requirement.
2. Download only after explicit confirmation; support pause/resume and cancellation.
3. Verify SHA-256 before marking the model usable.
4. Store model files in app-private storage; never execute arbitrary downloaded binaries.
5. Keep chat history local. No upload of conversation content to remote inference.
6. Expose unload/release controls and handle low-memory, cancellation, corrupt model and insufficient storage.
7. Do not claim GPU acceleration unless the selected backend actually reports it.

## Integration stages
- A: model catalog, secure download/import and metadata inspection.
- B: native llama.cpp runtime for arm64-v8a, with token streaming into the chat UI.
- C: benchmark on ROG Phone 9 (tokens/sec, first-token latency, peak memory, temperature/throttling).
- D: choose default model based on measured stability, not parameter count alone.

## Upstream references
- https://github.com/ggml-org/llama.cpp/blob/master/docs/android.md
- https://github.com/ggml-org/llama.cpp/blob/master/docs/build.md
