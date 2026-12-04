#!/usr/bin/env bash
set -euo pipefail

input="typewriter.png"
output="typewriter_round.png"

w=$(magick identify -format "%w" "$input")
h=$(magick identify -format "%h" "$input")

min_dim=$((w < h ? w : h))
radius=$(( (min_dim * 225 + 500) / 1000 ))
x2=$((w - 1))
y2=$((h - 1))

magick "$input" -alpha set \
    \( -size "${w}x${h}" xc:none \
       -draw "roundrectangle 0,0,${x2},${y2},${radius},${radius}" \
       -alpha extract \) \
    -compose CopyOpacity -composite \
    "$output"
