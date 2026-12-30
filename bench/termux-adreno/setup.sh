#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

ROOT="$HOME/virus-llama-bench"
SRC="$ROOT/llama.cpp"
BUILD="$SRC/build"
mkdir -p "$ROOT"

pkg update -y
# Package names differ between Termux repositories; try known development packages.
pkg install -y git cmake ninja clang make pkg-config python
pkg install -y opencl-headers ocl-icd || {
  echo "ERROR: Termux OpenCL headers/ICD loader packages are unavailable."
  echo "Install compatible OpenCL headers and loader for Termux before continuing."
  exit 2
}

if [ ! -d "$SRC/.git" ]; then
  git clone --depth 1 https://github.com/ggml-org/llama.cpp.git "$SRC"
else
  git -C "$SRC" fetch --depth 1 origin
  git -C "$SRC" reset --hard origin/master
fi

COMMIT="$(git -C "$SRC" rev-parse HEAD)"
printf '%s\n' "$COMMIT" | tee "$ROOT/llama-commit.txt"
echo "Building llama.cpp commit: $COMMIT"

cmake -S "$SRC" -B "$BUILD" -G Ninja \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_C_COMPILER=clang \
  -DCMAKE_CXX_COMPILER=clang++ \
  -DGGML_OPENCL=ON \
  -DGGML_OPENCL_USE_ADRENO_KERNELS=ON \
  -DGGML_VULKAN=OFF \
  -DGGML_METAL=OFF \
  -DGGML_CUDA=OFF \
  -DGGML_NATIVE=OFF \
  -DGGML_OPENMP=OFF \
  -DLLAMA_BUILD_TESTS=OFF \
  -DLLAMA_BUILD_EXAMPLES=ON \
  -DLLAMA_BUILD_SERVER=OFF \
  -DLLAMA_BUILD_COMMON=ON

cmake --build "$BUILD" --target llama-cli llama-bench -j 4
printf '\nBuild complete. Binaries:\n'
find "$BUILD" -type f \( -name llama-cli -o -name llama-bench \) -print
