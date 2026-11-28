#!/bin/bash
# Puts builds on Cloudflare, where the apps look for them.
#   ./publish.sh android   the newest APK → in-app update for every Android phone
#   ./publish.sh ios       the newest iPhone app → SideStore / AltStore source
#   ./publish.sh web       the web app (listen.audiohubapp.com) + the weekly StoryShots list
#   ./publish.sh models    speech-recognition models (once; they don't change)
source "$(dirname "$0")/common.sh"
need node
cd "$APP"
B=$(last_build)

case "${1:-}" in
android)
  APK="$OUT/Inkwell-v1.0.$B.apk"
  [ -f "$APK" ] || { echo "No $APK — run ./build-android.sh first"; exit 1; }
  say "Android 1.0.$B → $DL_BASE"
  # The APK first and latest.json last, so no phone is told about a file that isn't there yet.
  put "$APK" app/Audiohub.apk application/vnd.android.package-archive
  put "$APK" app/Kathava.apk application/vnd.android.package-archive   # an old link keeps working
  put "$APK" "app/Inkwell-v1.0.$B.apk" application/vnd.android.package-archive "public, max-age=31536000"
  printf '{"version":"1.0.%s","apk":"app/Audiohub.apk","github":"%sapp/Inkwell-v1.0.%s.apk"}\n' "$B" "$DL_BASE" "$B" > "$STATE/latest.json"
  put "$STATE/latest.json" app/latest.json application/json "no-cache"
  cat "$STATE/latest.json"
  echo "Phones offer the update the next time the app opens."
  ;;
ios)
  IPA="$OUT/Audiohub-ios-$B.ipa"
  [ -f "$IPA" ] || IPA=$(ls -t "$OUT"/Audiohub-ios-*.ipa 2>/dev/null | head -1)
  [ -n "$IPA" ] && [ -f "$IPA" ] || { echo "No iPhone build — run ./build-ios.sh first"; exit 1; }
  N=$(basename "$IPA" .ipa); N=${N#Audiohub-ios-}
  say "iPhone build $N → $DL_BASE"
  put "$IPA" "ios/Audiohub-$N.ipa" application/octet-stream "public, max-age=31536000"
  put public/icon-512.png ios/icon-512.png image/png
  node "$KIT/altstore.mjs" "$N" "$DL_BASE" "$(stat -f%z "$IPA")" > "$STATE/altstore.json"
  put "$STATE/altstore.json" ios/altstore.json application/json "no-cache"
  echo "SideStore source: ${DL_BASE}ios/altstore.json"
  ;;
web)
  say "Web app → Cloudflare Pages ($PAGES_PROJECT)"
  npm ci --no-audit --no-fund
  VITE_APP_VERSION="web-$(date +%Y%m%d)" VITE_DL_BASE="$DL_BASE" npx vite build
  node scripts/storyshots-index.mjs || echo "(StoryShots list skipped this time)"
  [ -f dist/storyshots.json ] && put dist/storyshots.json storyshots.json application/json
  wrangler pages deploy dist --project-name "$PAGES_PROJECT" --branch main --commit-dirty=true
  ;;
models)
  say "Speech-recognition models → ${DL_BASE}models/"
  T="$STATE/models"; mkdir -p "$T"; cd "$T"
  U=https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models
  [ -d sherpa-onnx-whisper-base ] || curl -fsSL "$U/sherpa-onnx-whisper-base.tar.bz2" | tar xj
  [ -d sherpa-onnx-moonshine-tiny-en-int8 ] || curl -fsSL "$U/sherpa-onnx-moonshine-tiny-en-int8.tar.bz2" | tar xj
  W=sherpa-onnx-whisper-base
  tar cf - $W/base-encoder.int8.onnx $W/base-decoder.int8.onnx $W/base-tokens.txt | gzip -6 > asr-whisper-base-int8.tar.gz
  tar cf - --exclude=test_wavs sherpa-onnx-moonshine-tiny-en-int8 | gzip -6 > asr-moonshine-tiny-en-int8.tar.gz
  for f in asr-whisper-base-int8.tar.gz asr-moonshine-tiny-en-int8.tar.gz; do
    put "$f" "models/$f" application/gzip "public, max-age=31536000"
  done
  ;;
*) sed -n 2,7p "$KIT/publish.sh"; exit 1 ;;
esac
