#!/bin/sh
# Puts the website together in _site/: the page (site/), the icon and the screenshots.
# Run it after tools/screenshots.py. Needs rsvg-convert.
set -e
cd "$(dirname "$0")/.."
rm -rf _site && mkdir _site
cp -r site/. _site/
cp -r screenshots _site/screenshots
cp docs/icon.svg _site/icon.svg
rsvg-convert -w 512 docs/icon.svg -o _site/icon.png
# A missing picture must stop the build, not show up as a hole in the page.
for f in $(grep -o 'screenshots/[a-z]*\.webp' site/index.html README.md README.fr.md | cut -d: -f2 | sort -u); do test -s "_site/$f" || { echo "Missing: $f"; exit 1; }; done
echo "_site/ is ready, $(du -sh _site | cut -f1)"
