# VIRUS standalone inference benchmark (Termux / Adreno 830)

This is an isolated diagnostic harness. It does **not** modify the VIRUS Android app or its native build.

Target: ASUS ROG Phone 9 / Snapdragon 8 Elite / Adreno 830 / Android 16 / Termux.

## Why this test exists

The current app's CPU inference stalls inside `llama_decode()`. This harness builds upstream llama.cpp directly in Termux and measures CPU-only versus Adreno OpenCL using the same GGUF file and benchmark parameters.

Upstream llama.cpp documents Android + Snapdragon 8 Elite + Adreno 830 support for OpenCL. OpenCL is a separate backend from Vulkan. The harness never enables Vulkan.

## Safety and test conditions

- Do not run while charging; remove the case if the phone is warm.
- Start near room temperature. Stop if the device becomes uncomfortably hot or Android reports severe thermal status.
- Keep at least 5 GB of free storage for source/build files and model access.
- Do not use `--mlock`.
- Do not enable Vulkan.
- The script does not download a model. Point it at the existing Qwen2.5-3B-Instruct GGUF.
- Model should be readable by Termux. If it is under Android shared storage, grant Termux storage access with `termux-setup-storage`.

## Build

In Termux:

```bash
pkg update
pkg install git cmake ninja clang make pkg-config python
termux-setup-storage
git clone --depth 1 https://github.com/RimerMike06/virusstudio.git
cd virusstudio
git checkout virus-benchmark-opencl
bash bench/termux-adreno/setup.sh
```

The build script installs available OpenCL development packages, clones upstream llama.cpp into `$HOME/virus-llama-bench/llama.cpp`, records its exact commit, and builds `llama-cli` and `llama-bench` with OpenCL enabled and Vulkan disabled.

If Termux cannot provide OpenCL headers/loader, the script stops with a clear message rather than silently building CPU-only.

## Configure Adreno's vendor OpenCL driver

Android's Adreno OpenCL driver is normally in `/vendor/lib64`. Termux may not discover it automatically. Check:

```bash
ls -l /vendor/lib64/libOpenCL_adreno.so
ls -ld /vendor/lib64
```

The benchmark runner creates a private ICD entry under `$PREFIX/etc/OpenCL/vendors` and sets `LD_LIBRARY_PATH` for the process. It does not modify system/vendor files. If Android blocks access to the vendor driver or its dependencies, the GPU test will report that clearly; do not try to bypass Android security.

## Run matched CPU and GPU tests

```bash
bash bench/termux-adreno/run-bench.sh /absolute/path/to/Qwen2.5-3B-Instruct-Q4_K_M.gguf
```

The runner:
1. records device, memory, temperature, llama.cpp commit and OpenCL device logs;
2. runs a CPU-only smoke test and benchmark (`-ngl 0`);
3. runs an OpenCL smoke test and benchmark (`-ngl 99`, F16 KV cache);
4. saves all output under `$HOME/virus-llama-bench/results/`.

The GPU run is valid only if logs identify a Qualcomm Adreno OpenCL device and report model layers offloaded to GPU. Merely seeing an OpenCL-enabled build is not proof of GPU execution.

## What to send back

Send the generated `results/latest/` folder as a ZIP, or at minimum:
- `summary.txt`
- `cpu.log`
- `opencl.log`
- `device.txt`

Do not send pairing codes, account tokens, or other secrets.

## Interpretation

Compare prompt processing (pp) and token generation (tg) separately. OpenCL may accelerate prompt processing substantially while token generation can be limited by CPU/GPU synchronization. The model's quantization matters: Q4_K is supported on Adreno 830, but Q4_0 has broader optimized-kernel coverage in some versions. If Q4_K_M is slow, a second controlled test with a pure Q4_0 model can distinguish backend limitations from model quantization effects.

No result from this standalone harness will be treated as proof that the VIRUS app itself works until the backend is integrated and tested in the app.
