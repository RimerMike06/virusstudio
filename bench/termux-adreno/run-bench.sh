#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail
MODEL="${1:-}"
if [ -z "$MODEL" ] || [ ! -r "$MODEL" ]; then
  echo "Usage: $0 /absolute/path/to/model.gguf"
  exit 2
fi
ROOT="$HOME/virus-llama-bench"
BUILD="$ROOT/llama.cpp/build"
CLI="$(find "$BUILD" -type f -name llama-cli -perm -111 | head -n1)"
BENCH="$(find "$BUILD" -type f -name llama-bench -perm -111 | head -n1)"
[ -x "$CLI" ] && [ -x "$BENCH" ] || { echo "Binaries not found; run setup.sh first."; exit 2; }

OUT="$ROOT/results/latest"
mkdir -p "$OUT"
{
  date
  getprop ro.product.model
  getprop ro.build.version.release
  getprop ro.build.version.sdk
  getprop ro.soc.model
  getprop ro.hardware
  grep -m1 -E 'MemTotal|MemAvailable' /proc/meminfo || true
  echo "battery_temp_tenths_C=$(dumpsys battery 2>/dev/null | awk '/temperature:/ {print $2; exit}')"
  echo "llama_commit=$(cat "$ROOT/llama-commit.txt" 2>/dev/null || echo unknown)"
  echo "model=$MODEL"
  ls -lh "$MODEL"
} | tee "$OUT/device.txt"

VENDOR="/vendor/lib64"
ICD_DIR="$PREFIX/etc/OpenCL/vendors"
mkdir -p "$ICD_DIR"
if [ -r "$VENDOR/libOpenCL_adreno.so" ]; then
  printf '%s\n' "$VENDOR/libOpenCL_adreno.so" > "$ICD_DIR/adreno.icd"
else
  echo "Adreno vendor OpenCL library not readable at $VENDOR/libOpenCL_adreno.so" | tee "$OUT/opencl-unavailable.txt"
fi
export LD_LIBRARY_PATH="$VENDOR:$PREFIX/lib:${LD_LIBRARY_PATH:-}"

echo "=== CPU smoke ===" | tee "$OUT/cpu.log"
"$CLI" -m "$MODEL" -ngl 0 -c 1024 -b 128 -ub 64 -t 4 -p "Reply with one short sentence: explain what a local language model is." -n 48 --no-display-prompt 2>&1 | tee -a "$OUT/cpu.log"
echo "=== CPU benchmark ===" | tee -a "$OUT/cpu.log"
"$BENCH" -m "$MODEL" -ngl 0 -p 512 -n 128 -r 3 -t 4 -b 128 -ub 64 2>&1 | tee -a "$OUT/cpu.log"

echo "=== OpenCL smoke (F16 KV) ===" | tee "$OUT/opencl.log"
"$CLI" -m "$MODEL" -ngl 99 -c 1024 -b 128 -ub 64 -t 4 -ctk f16 -ctv f16 -p "Reply with one short sentence: explain what a local language model is." -n 48 --no-display-prompt 2>&1 | tee -a "$OUT/opencl.log"
echo "=== OpenCL benchmark ===" | tee -a "$OUT/opencl.log"
"$BENCH" -m "$MODEL" -ngl 99 -p 512 -n 128 -r 3 -t 4 -b 128 -ub 64 2>&1 | tee -a "$OUT/opencl.log"

{
  echo "CPU backend markers:"
  grep -Ei 'load_tensors|CPU_KLEIDIAI|prompt eval|eval time|tokens per second|pp[0-9]|tg[0-9]' "$OUT/cpu.log" || true
  echo
  echo "OpenCL backend markers:"
  grep -Ei 'ggml_opencl|QUALCOMM|Adreno|offloaded|load_tensors|prompt eval|eval time|tokens per second|pp[0-9]|tg[0-9]|error|failed' "$OUT/opencl.log" || true
} | tee "$OUT/summary.txt"

echo "Results saved to: $OUT"
