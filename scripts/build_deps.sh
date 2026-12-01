#!/usr/bin/env bash
# Cross-compiles PrusaSlicer's dependencies (Boost, TBB, CGAL, OpenVDB, z3, ...) for Android arm64.
# Result: build/deps-install (static libraries + headers). Takes 1–2 hours on a 4-core machine.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PS="$ROOT/external/PrusaSlicer"
: "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the Android NDK directory}"

BUILD="$ROOT/build/deps"
PREFIX="$ROOT/build/deps-install"
export KESLICER_DEPS_PREFIX="$PREFIX"

# Compilers for the autotools-based recipes (GMP, MPFR).
API=28
TC="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
export CC="$TC/aarch64-linux-android$API-clang"
export CXX="$TC/aarch64-linux-android$API-clang++"
export AR="$TC/llvm-ar" RANLIB="$TC/llvm-ranlib" NM="$TC/llvm-nm" STRIP="$TC/llvm-strip" LD="$TC/ld.lld"

# Eigen probes for a Fortran compiler and would pick the host gfortran – point it nowhere.
export FC=/nonexistent/gfortran

# GUI, networking and STEP libraries are not needed on Android.
EXCLUDES="wxWidgets|GLEW|OpenCSG|CURL|OpenSSL|OCCT|Catch2"

cmake -S "$PS/deps" -B "$BUILD" -G Ninja \
    -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_TOOLCHAIN_FILE="$ROOT/native/cmake/android-arm64.toolchain.cmake" \
    -DPrusaSlicer_deps_PACKAGE_EXCLUDES="$EXCLUDES" \
    -DPrusaSlicer_deps_DEP_INSTALL_PREFIX="$PREFIX" \
    -DPrusaSlicer_deps_DEP_DOWNLOAD_DIR="$ROOT/build/deps-download" \
    -DDEP_MAX_THREADS="$(nproc)"

# Top level sequential, every dependency builds in parallel internally (PrusaSlicer's recommendation).
cmake --build "$BUILD" -j1
echo "Dependencies installed into $PREFIX"
