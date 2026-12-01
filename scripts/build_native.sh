#!/usr/bin/env bash
# Builds libslic3r + the JNI bridge into libkeslicer.so and copies it into the app.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PS="$ROOT/external/PrusaSlicer"
PREFIX="$ROOT/build/deps-install"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the Android NDK directory}"
export KESLICER_DEPS_PREFIX="$PREFIX"

cmake -S "$ROOT/native" -B "$ROOT/build/native" -G Ninja \
    -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_TOOLCHAIN_FILE="$ROOT/native/cmake/android-arm64.toolchain.cmake" \
    -DPS_SOURCE_DIR="$PS" \
    -DCMAKE_PREFIX_PATH="$PREFIX"

cmake --build "$ROOT/build/native" --target keslicer -j"$(nproc)"

OUT="$ROOT/app/src/main/jniLibs/arm64-v8a"
mkdir -p "$OUT"
cp "$ROOT/build/native/libkeslicer.so" "$OUT/"
"$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-unneeded "$OUT/libkeslicer.so"
ls -lh "$OUT/libkeslicer.so"
