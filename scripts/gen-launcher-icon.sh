#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Regenerates the adaptive launcher icon's foreground/monochrome PNGs (one
# per density) from docs/design/brand/ishell_mark_1024.png. Reproducible:
# deterministic ffmpeg filter graph, no randomness, same input bytes always
# produce the same output bytes.
#
# minSdk is 26 (the API level that introduced adaptive icons), so there is no
# legacy/pre-adaptive icon to also generate here.
set -euo pipefail

cd "$(dirname "$0")/.."

SRC="docs/design/brand/ishell_mark_1024.png"
RES_DIR="app/src/main/res"

# Mark's bounding box inside the 1024x1024 source (measured once with
# `ffmpeg -i "$SRC" -vf alphaextract,cropdetect=24:1:0 ...` — see the PR
# description). The source asset is a fixed, versioned file; recompute this
# only if docs/design/brand/ishell_mark_1024.png itself changes.
BBOX_W=784
BBOX_H=576
BBOX_X=120
BBOX_Y=228

# Adaptive icon canvas is 108dp; the safe zone is a centered 66dp square
# (docs/design.md §9) -- the mark's bounding box is scaled so its longer
# side equals 66/108 of the canvas, then centered on transparent padding.
# canvas = 108 * scale, mark = canvas * 66/108, both exact integers for
# every density below.
declare -A DENSITY_SCALE=( [mdpi]=1 [hdpi]=1.5 [xhdpi]=2 [xxhdpi]=3 [xxxhdpi]=4 )

for density in "${!DENSITY_SCALE[@]}"; do
  scale=${DENSITY_SCALE[$density]}
  canvas=$(awk -v s="$scale" 'BEGIN { printf "%d", 108 * s }')
  mark=$(awk -v c="$canvas" 'BEGIN { printf "%d", c * 66 / 108 }')
  dir="$RES_DIR/drawable-$density"
  mkdir -p "$dir"

  fg="$dir/ic_launcher_foreground.png"
  ffmpeg -y -loglevel error -i "$SRC" -vf \
    "crop=${BBOX_W}:${BBOX_H}:${BBOX_X}:${BBOX_Y},scale=w=${mark}:h=${mark}:force_original_aspect_ratio=decrease,pad=${canvas}:${canvas}:(ow-iw)/2:(oh-ih)/2:color=0x00000000" \
    -frames:v 1 -update 1 "$fg"

  # Monochrome (Android 13+ themed icons): same alpha silhouette, flattened
  # to a single opaque tone -- the system discards the color and tints by
  # alpha, so the exact tone chosen here doesn't matter.
  mono="$dir/ic_launcher_monochrome.png"
  ffmpeg -y -loglevel error -i "$fg" -f lavfi -i "color=c=black:s=${canvas}x${canvas}" \
    -filter_complex "[0]alphaextract[a];[1][a]alphamerge" \
    -frames:v 1 -update 1 "$mono"

  echo "generated $fg and $mono (${canvas}x${canvas}, mark ${mark}x${mark})"
done
