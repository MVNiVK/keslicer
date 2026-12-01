#!/usr/bin/env bash
# Small, idempotent edits to PrusaSlicer's dependency recipes so that they cross-compile for Android.
set -euo pipefail
PS="${1:?usage: patch_prusaslicer.sh <PrusaSlicer dir>}"
D="$PS/deps"
MARK="$PS/.keslicer_patched"
[ -f "$MARK" ] && { echo "already patched"; exit 0; }

must_change() { # file, sed-expression, description
    local before after
    before="$(md5sum "$1")"
    sed -i "$2" "$1"
    after="$(md5sum "$1")"
    if [ "$before" = "$after" ]; then echo "PATCH FAILED: $3 ($1)"; exit 1; fi
    echo "patched: $3"
}

# GMP / MPFR: download from the GNU mirror (gmplib.org often refuses CI downloads), no hand-written asm.
must_change "$D/+GMP/GMP.cmake"   's#https://gmplib.org/download/gmp/gmp-6.2.1.tar.bz2#https://ftp.gnu.org/gnu/gmp/gmp-6.2.1.tar.bz2#' "GMP mirror"
must_change "$D/+GMP/GMP.cmake"   's#--enable-cxx=yes#--enable-cxx=no --disable-assembly#' "GMP without C++ and assembly"
must_change "$D/+MPFR/MPFR.cmake" 's#https://www.mpfr.org/mpfr-4.2.1/mpfr-4.2.1.tar.bz2#https://ftp.gnu.org/gnu/mpfr/mpfr-4.2.1.tar.bz2#' "MPFR mirror"

# libpng is not part of the Android NDK – build it like on Windows/macOS, without NEON.
must_change "$D/+PNG/PNG.cmake" 's#^if (MSVC OR APPLE)#if (MSVC OR APPLE OR ANDROID)#' "build libpng"
must_change "$D/+PNG/PNG.cmake" '0,/^    if (APPLE)$/s//    if (APPLE OR ANDROID)/' "libpng without NEON"

# oneTBB: do not turn warnings of the newer NDK clang into errors.
must_change "$D/+TBB/TBB.cmake" 's#-DTBB_TEST=OFF#-DTBB_TEST=OFF\n        -DTBB_STRICT=OFF#' "TBB non-strict"

# OpenVDB: skip the vdb_print tool (needs libatomic on ARM).
must_change "$D/+OpenVDB/OpenVDB.cmake" 's#if (${CMAKE_SYSTEM_PROCESSOR} MATCHES "arm" OR#if (ANDROID OR ${CMAKE_SYSTEM_PROCESSOR} MATCHES "arm" OR#' "OpenVDB without vdb_print"

touch "$MARK"
