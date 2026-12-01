#!/usr/bin/env bash
# Downloads the pinned PrusaSlicer release into external/PrusaSlicer and applies the Android tweaks.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PS_TAG="${PS_TAG:-$(tr -d '[:space:]' < "$ROOT/PRUSASLICER_VERSION")}"
DEST="$ROOT/external/PrusaSlicer"

if [ ! -f "$DEST/src/libslic3r/Print.cpp" ]; then
    rm -rf "$DEST"
    git clone --depth 1 --branch "$PS_TAG" https://github.com/prusa3d/PrusaSlicer.git "$DEST"
fi
"$ROOT/scripts/patch_prusaslicer.sh" "$DEST"
"$ROOT/scripts/patch_sources.sh" "$DEST"
echo "PrusaSlicer $PS_TAG ready in $DEST"
