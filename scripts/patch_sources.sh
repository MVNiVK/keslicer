#!/usr/bin/env bash
# Idempotent edits of PrusaSlicer sources (not of dependency recipes) needed for Android.
# Kept apart from patch_prusaslicer.sh so that changes here do not invalidate the dependency cache.
set -euo pipefail
PS="${1:?usage: patch_sources.sh <PrusaSlicer dir>}"
MARK="$PS/.keslicer_sources_patched"
[ -f "$MARK" ] && { echo "sources already patched"; exit 0; }

# libigl: GMP's C++ interface (gmpxx) is not built for Android – use the same code path as on Windows.
for f in "$PS/bundled_deps/libigl/igl/copyleft/cgal/assign_scalar.h" "$PS/bundled_deps/libigl/igl/copyleft/cgal/assign_scalar.cpp"; do
    sed -i 's/^#ifndef WIN32$/#if !defined(WIN32) \&\& !defined(__ANDROID__)/' "$f"
    grep -q '__ANDROID__' "$f" || { echo "PATCH FAILED: $f"; exit 1; }
    echo "patched: $(basename "$f")"
done

touch "$MARK"
