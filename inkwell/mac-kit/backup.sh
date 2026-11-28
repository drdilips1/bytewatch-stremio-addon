#!/bin/bash
# The code's only copy now lives on this Mac, so keep a dated backup elsewhere.
# Makes one file with every branch and its history. Restore it as SETUP.md step 5 shows
# (git init, the .git/shallow line, git fetch <file>): the history starts at a cut-off commit,
# so a plain `git clone <file>` refuses it.
#   ./backup.sh                       → ~/AudiohubBuilds/backups/
#   ./backup.sh "/path/to/iCloud or Google Drive folder"
source "$(dirname "$0")/common.sh"
DEST="${1:-$OUT/backups}"
mkdir -p "$DEST"
cd "$APP/.."
F="$DEST/bytewatch-stremio-addon-$(date +%Y%m%d).bundle"
git bundle create "$F" --all
git bundle verify "$F" >/dev/null && ls -lh "$F"
# Keep the newest 10.
ls -t "$DEST"/bytewatch-stremio-addon-*.bundle | tail -n +11 | while read -r old; do rm -f "$old"; done
