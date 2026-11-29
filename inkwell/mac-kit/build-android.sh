#!/bin/bash
# Builds the signed Android app on the Mac, the same steps GitHub used to run
# (.github/workflows/inkwell-apk.yml). Result: ~/AudiohubBuilds/Inkwell-v1.0.N.apk
#   ./build-android.sh              build the next number
#   ./build-android.sh --publish    build, then upload it as the update everyone gets
source "$(dirname "$0")/common.sh"
need node; need npm
[ -n "$JAVA_HOME" ] || { echo "Java 21 not found — see SETUP.md step 2"; exit 1; }
[ -d "$ANDROID_HOME/platforms" ] || { echo "Android SDK not found at $ANDROID_HOME — see SETUP.md step 3"; exit 1; }

# Updates only install over the old app when every build is signed with the same key,
# so there is no "throwaway key" here: no key, no build.
[ -f "$KEYSTORE" ] || { echo "Signing key not found: $KEYSTORE — see SETUP.md step 5"; exit 1; }
PASS=$(security find-generic-password -s audiohub-keystore -a "$KEY_ALIAS" -w 2>/dev/null) ||
  { echo "Keystore password isn't in the Keychain yet — see SETUP.md step 5"; exit 1; }

BUILD=$(next_build)
export VERSION_CODE=$BUILD VERSION_NAME="1.0.$BUILD"
say "Audiohub $VERSION_NAME"

say "Voice engine (sherpa-onnx)"
AAR="$APP/android/app/libs/sherpa-onnx.aar"
mkdir -p "$(dirname "$AAR")"
if [ ! -s "$STATE/sherpa-onnx.aar" ]; then
  for v in 1.13.8 1.13.7 1.13.6 1.13.5 1.13.4 1.13.3 1.13.2 1.13.1 1.13.0 1.12.15 1.12.14 1.12.13; do
    for url in "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$v/sherpa-onnx-$v.aar" \
               "https://huggingface.co/csukuangfj2/sherpa-onnx-libs/resolve/main/android/aar/sherpa-onnx-$v.aar"; do
      curl -fsSL --retry 3 -o "$STATE/sherpa-onnx.aar" "$url" && { echo "sherpa-onnx $v"; break 2; }
    done
  done
fi
[ -s "$STATE/sherpa-onnx.aar" ] || { echo "Could not download the sherpa-onnx AAR"; exit 1; }
cp "$STATE/sherpa-onnx.aar" "$AAR"

say "Screens"
cd "$APP"
npm ci --no-audit --no-fund
VITE_APP_VERSION="$VERSION_NAME" VITE_DL_BASE="$DL_BASE" npm run build
npx cap sync android

say "Signed APK"
cd "$APP/android"
chmod +x gradlew
INKWELL_KEYSTORE="$KEYSTORE" INKWELL_KEYSTORE_PASSWORD="$PASS" INKWELL_KEY_ALIAS="$KEY_ALIAS" INKWELL_KEY_PASSWORD="$PASS" \
  ./gradlew assembleRelease --no-daemon -q
APK="$OUT/Inkwell-v$VERSION_NAME.apk"
OLD="$HOME/AudiohubKeys/inkwell-old.jks"
if [ -f "$OLD" ]; then
  # Key rotation: phones with the old GitHub key (1.0.264 and older) and phones with this Mac's
  # key (1.0.300) both accept the update; the old ones move to the new key by themselves.
  # Android 9+ uses the new key; older phones check the old one.
  say "Both keys (old → new)"
  OLD_ALIAS=$(cat "$HOME/AudiohubKeys/inkwell-old.alias")
  export OLD_PASS NEW_PASS="$PASS" OLD_KEY_PASS
  OLD_PASS=$(security find-generic-password -s audiohub-keystore-old -a "$OLD_ALIAS" -w)
  OLD_KEY_PASS=$(security find-generic-password -s audiohub-keystore-old-key -a "$OLD_ALIAS" -w 2>/dev/null || echo "$OLD_PASS")
  SIGNER=$(ls -d "$ANDROID_HOME"/build-tools/*/apksigner | tail -1)
  LINEAGE="$HOME/AudiohubKeys/rotation.lineage"
  [ -f "$LINEAGE" ] || "$SIGNER" rotate --out "$LINEAGE" \
    --old-signer --ks "$OLD" --ks-key-alias "$OLD_ALIAS" --ks-pass env:OLD_PASS --key-pass env:OLD_KEY_PASS \
    --new-signer --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" --ks-pass env:NEW_PASS --key-pass env:NEW_PASS
  "$SIGNER" sign --out "$APK" --lineage "$LINEAGE" --rotation-min-sdk-version 28 \
    --ks "$OLD" --ks-key-alias "$OLD_ALIAS" --ks-pass env:OLD_PASS --key-pass env:OLD_KEY_PASS \
    --next-signer --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" --ks-pass env:NEW_PASS --key-pass env:NEW_PASS \
    app/build/outputs/apk/release/app-release.apk
  "$SIGNER" verify --print-certs "$APK" | grep -E 'Signer|SHA-256' | head -6
else
  cp app/build/outputs/apk/release/app-release.apk "$APK"
fi
echo "$BUILD" > "$STATE/build-number"
ls -lh "$APK"

if [ "${1:-}" = "--publish" ]; then "$KIT/publish.sh" android; else
  echo; echo "Try it: drag $APK to the phone (or: adb install -r \"$APK\")."
  echo "Send it to everyone: $KIT/publish.sh android"
fi
