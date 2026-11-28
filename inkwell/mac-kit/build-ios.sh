#!/bin/bash
# Builds the iPhone app (.ipa, unsigned: SideStore / AltStore signs it with your Apple ID),
# the same steps GitHub used to run (.github/workflows/audiohub-ios.yml).
# Works in a copy of the code, so the iPhone-only plugins never touch package.json here.
#   ./build-ios.sh              build → ~/AudiohubBuilds/Audiohub-ios-N.ipa
#   ./build-ios.sh --publish    build, then update the SideStore source
source "$(dirname "$0")/common.sh"
need node; need xcodebuild; need rsync
N=$(date +%Y%m%d%H%M)            # iPhone builds count by date
W="$STATE/ios-work"
say "iPhone build $N"
mkdir -p "$W"
rsync -a --delete --exclude /node_modules --exclude /android --exclude /ios --exclude '/dist*' --exclude /out "$APP/" "$W/"
cd "$W"

npm ci --no-audit --no-fund
CORE=$(node -p "require('@capacitor/core/package.json').version")
PLUGINS="transcribe files player unpack mail downloads tts"
for p in $PLUGINS; do npm pkg set "dependencies.inkwell-$p-ios=file:ios-plugins/$p"; done
args=(); for p in $PLUGINS; do args+=("./ios-plugins/$p"); done
npm i --install-links --no-audit --no-fund "@capacitor/ios@$CORE" "${args[@]}"

VITE_APP_VERSION="ios-$N" VITE_DL_BASE="$DL_BASE" npx vite build
rm -rf ios
npx cap add ios
npx cap sync ios

say "Icon, splash and permissions"
A=ios/App/App/Assets.xcassets
icon=$(ls $A/AppIcon.appiconset/*.png | head -1)
sips -z 1024 1024 public/icon-512.png --out "$icon" >/dev/null
for f in $A/Splash.imageset/*.png; do
  sips -z 512 512 public/icon-512.png --out "$STATE/s.png" >/dev/null
  sips -p 2732 2732 --padColor 101012 "$STATE/s.png" --out "$f" >/dev/null
done
P=ios/App/App/Info.plist
pb() { /usr/libexec/PlistBuddy -c "$1" "$P" 2>/dev/null || true; }
pb "Delete :CFBundleDisplayName"
pb "Add :CFBundleDisplayName string Audiohub"
pb "Add :UIBackgroundModes array"
pb "Add :UIBackgroundModes:0 string audio"
pb "Add :NSAppTransportSecurity dict"
pb "Add :NSAppTransportSecurity:NSAllowsArbitraryLoads bool true"
pb "Add :NSAppTransportSecurity:NSAllowsArbitraryLoadsInWebContent bool true"
pb "Add :NSAppTransportSecurity:NSAllowsLocalNetworking bool true"
pb "Add :NSLocalNetworkUsageDescription string Audiohub connects to your home server (Audiobookshelf, qBittorrent)."
pb "Add :NSMicrophoneUsageDescription string Ask questions about your book by voice, and record your own voice notes in a book."
pb "Add :NSSpeechRecognitionUsageDescription string Shows the words of your audiobook as it plays (Text), and lets you ask questions by voice."
pb "Add :ITSAppUsesNonExemptEncryption bool false"
pb "Add :UIFileSharingEnabled bool true"
pb "Add :LSSupportsOpeningDocumentsInPlace bool true"
pb "Add :CFBundleURLTypes array"
pb "Add :CFBundleURLTypes:0 dict"
pb "Add :CFBundleURLTypes:0:CFBundleURLName string app.audiohub.links"
pb "Add :CFBundleURLTypes:0:CFBundleURLSchemes array"
pb "Add :CFBundleURLTypes:0:CFBundleURLSchemes:0 string audiohub"

say "Xcode build"
cd ios/App
if [ -d App.xcworkspace ]; then SRC=(-workspace App.xcworkspace); else SRC=(-project App.xcodeproj); fi
B=$(last_build)
xcodebuild -quiet "${SRC[@]}" -scheme App -configuration Release -sdk iphoneos -destination 'generic/platform=iOS' \
  -derivedDataPath "$PWD/build" MARKETING_VERSION="1.0.$B" CURRENT_PROJECT_VERSION="$N" \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY="" build
rm -rf Payload && mkdir Payload
cp -R build/Build/Products/Release-iphoneos/App.app Payload/
IPA="$OUT/Audiohub-ios-$N.ipa"
rm -f "$IPA"; zip -qry "$IPA" Payload
ls -lh "$IPA"

if [ "${1:-}" = "--publish" ]; then "$KIT/publish.sh" ios; else
  echo "Install now: AltServer menu → hold Option → Sideload .ipa → $IPA"
  echo "Or update everyone's SideStore: $KIT/publish.sh ios"
fi
