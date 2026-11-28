#!/bin/bash
# Shared by the kit's scripts: settings, tools, the next build number.
set -euo pipefail
KIT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP="$(cd "$KIT/.." && pwd)"          # the inkwell/ folder
STATE="$HOME/.audiohub-kit"
mkdir -p "$STATE"

if [ ! -f "$HOME/.audiohub-kit.env" ]; then
  echo "First copy the settings:  cp \"$KIT/kit.env.example\" ~/.audiohub-kit.env   (then check them)"; exit 1
fi
# shellcheck disable=SC1091
source "$HOME/.audiohub-kit.env"
mkdir -p "$OUT"

# Java 21 and the Android SDK where SETUP.md puts them.
export JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home -v 21 2>/dev/null || true)}"
if [ -z "${ANDROID_HOME:-}" ]; then
  for d in /opt/homebrew/share/android-commandlinetools /usr/local/share/android-commandlinetools "$HOME/Library/Android/sdk"; do
    [ -d "$d/platforms" ] && { ANDROID_HOME="$d"; break; }
  done
fi
export ANDROID_HOME="${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"

say() { printf '\n\033[1m== %s\033[0m\n' "$*"; }
need() { command -v "$1" >/dev/null 2>&1 || { echo "Missing: $1 — see SETUP.md"; exit 1; }; }

# The build number of the last build, and the next one.
last_build() { cat "$STATE/build-number" 2>/dev/null || echo $((FIRST_BUILD - 1)); }
next_build() { echo $(( $(last_build) + 1 )); }

wrangler() { npx --yes wrangler@4 "$@"; }
# Upload one file to the R2 bucket:  put <local file> <path in bucket> <content type> [cache]
put() {
  wrangler r2 object put "$R2_BUCKET/$2" --file "$1" --content-type "$3" \
    --cache-control "${4:-public, max-age=300}" --remote
}
