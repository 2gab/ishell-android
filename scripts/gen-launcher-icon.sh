#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Regenerates every PNG made from docs/design/brand/ishell_mark_1024.png: the
# adaptive launcher icon's foreground/monochrome (one per density) and
# drawable-nodpi/ic_ishell_mark.png; and, from ishell_icon_1024.png, the store
# listing's icon. Reproducible: deterministic ffmpeg filter
# graph, no randomness, same input bytes always produce the same output bytes.
#
# This script is GPL; the PNGs it reads and writes are the ishell logo and are
# not (see the .license file next to each of them).
#
# minSdk is 26 (the API level that introduced adaptive icons), so there is no
# legacy/pre-adaptive icon to also generate here.
set -euo pipefail

cd "$(dirname "$0")/.."

SRC="docs/design/brand/ishell_mark_1024.png"
RES_DIR="app/src/main/res"

# The whole mark (spiral and three waves, the faintest one included) inside
# the 1024x1024 source: bounding box (111,130)-(913,894), smallest enclosing
# circle centered at (548,534) with radius 443. Recompute only if the source
# file changes.
#
# An adaptive icon is a 108dp canvas whose safe zone is the centered circle
# 66dp across (docs/design.md §9). The enclosing circle is scaled to 62dp, so
# the mark keeps 2dp from the edge of the safe zone under any launcher mask:
# the canvas is 2 * 443 * 108 / 62 = 1543 source pixels, mark's circle centered.
CANVAS=1543
PAD_X=$((CANVAS / 2 - 548))
PAD_Y=$((CANVAS / 2 - 534))

# Scaled with premultiplied alpha, so transparent pixels don't darken the edges.
scaled() { echo "premultiply=inplace=1,scale=$1:flags=area,unpremultiply=inplace=1,format=rgba"; }

declare -A DENSITY_PX=( [mdpi]=108 [hdpi]=162 [xhdpi]=216 [xxhdpi]=324 [xxxhdpi]=432 )

for density in "${!DENSITY_PX[@]}"; do
  px=${DENSITY_PX[$density]}
  dir="$RES_DIR/drawable-$density"
  mkdir -p "$dir"

  fg="$dir/ic_launcher_foreground.png"
  ffmpeg -y -loglevel error -i "$SRC" -vf \
    "format=gbrap,pad=${CANVAS}:${CANVAS}:${PAD_X}:${PAD_Y}:color=0x00000000,$(scaled "$px:$px")" \
    -frames:v 1 -update 1 "$fg"

  # Monochrome (Android 13+ themed icons): the same silhouette in one opaque
  # tone. The system tints by alpha, so the waves' transparency is flattened
  # first -- otherwise the outer ones would all but vanish.
  mono="$dir/ic_launcher_monochrome.png"
  ffmpeg -y -loglevel error -i "$SRC" -vf \
    "format=gbrap,pad=${CANVAS}:${CANVAS}:${PAD_X}:${PAD_Y}:color=0x00000000,lutrgb=r=0:g=0:b=0:a='clip(val*4,0,255)',$(scaled "$px:$px")" \
    -frames:v 1 -update 1 "$mono"

  echo "generated $fg and $mono (${px}x${px})"
done

# The mark alone, whole, with 8 source pixels around its bounding box.
mark="$RES_DIR/drawable-nodpi/ic_ishell_mark.png"
ffmpeg -y -loglevel error -i "$SRC" -vf \
  "format=gbrap,crop=818:780:103:122,$(scaled "192:-1")" \
  -frames:v 1 -update 1 "$mark"
echo "generated $mark"

# The store listing's icon: the logo with its background, 512x512.
for locale in en-US pt-BR; do
  icon="fastlane/metadata/android/$locale/images/icon.png"
  mkdir -p "$(dirname "$icon")"
  ffmpeg -y -loglevel error -i docs/design/brand/ishell_icon_1024.png \
    -vf "scale=512:512:flags=area" -frames:v 1 -update 1 "$icon"
  echo "generated $icon"
done
