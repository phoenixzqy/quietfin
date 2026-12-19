#!/usr/bin/env bash
set -euo pipefail

case "${1:-}" in
  arm64) cpu=arm64 ;;
  x64) cpu=x86_64 ;;
  *) echo 'Usage: bash scripts/mac-preview.sh arm64|x64' >&2; exit 2 ;;
esac
arch=$1
env -u QUIETFIN_MAC_IDENTITY -u QUIETFIN_NOTARY_PROFILE npm run pack -- darwin "$arch"
app="out/Quietfin-darwin-$arch/Quietfin.app"
[[ "$(lipo -archs "$app/Contents/MacOS/Quietfin")" == "$cpu" ]]
codesign --force --deep --sign - --preserve-metadata=entitlements,flags,runtime "$app"
codesign --verify --deep --strict "$app"
ditto -c -k --keepParent "$app" "Quietfin-darwin-$arch-preview.zip"
