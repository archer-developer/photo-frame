#!/bin/zsh
# Renders icons-src/{frame,updater}.svg into mipmap-*/ic_launcher.png for both apps.
set -euo pipefail
cd "${0:A:h}/.."
typeset -A sizes
sizes=(mdpi 48 hdpi 72 xhdpi 96 xxhdpi 144 xxxhdpi 192)
for pair in "frame:app" "updater:updater"; do
  svg=${pair%%:*}; mod=${pair##*:}
  for d in ${(k)sizes}; do
    out=$mod/src/main/res/mipmap-$d
    mkdir -p $out
    rsvg-convert -w $sizes[$d] -h $sizes[$d] icons-src/$svg.svg -o $out/ic_launcher.png
  done
done
rsvg-convert -w 512 -h 512 icons-src/frame.svg -o icons-src/frame-512.png
rsvg-convert -w 512 -h 512 icons-src/updater.svg -o icons-src/updater-512.png
echo "icons rendered"
