#!/usr/bin/env bash
# Makes Narrato-reel.mp4 (1080x1920, 36 s) from scratch: Narrato's own voices, music bed, animated scenes.
# Run from this folder: ./make.sh        (ONLY=hook,cta ./make.sh remakes just those voice lines)
set -euo pipefail
cd "$(dirname "$0")"
REPO=../..
VOICES=$REPO/paper2audio/android/app/src/lite/assets/voices
MODEL=${MODEL:-$HOME/.cache/narrato/sherpa-onnx-pocket-tts-int8-2026-01-26}

# 1. Tools and the voice engine (Pocket TTS, the same model the app uses).
pip install --quiet sherpa-onnx==1.13.8 numpy soundfile audiotsm pillow
if [ ! -f "$MODEL/lm_main.int8.onnx" ]; then
  mkdir -p "$(dirname "$MODEL")"
  curl -fsSL "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/$(basename "$MODEL").tar.bz2" | tar xj -C "$(dirname "$MODEL")"
fi
F=$REPO/paper2audio/android/app/src/main/res/font
cp "$F/dm_serif_display.ttf" "$F/reader_literata.ttf" assets/
cp "$REPO/paper2audio/ios/public/icon-1024.png" assets/

# 2. Voice lines (edit LINES in voice.py), mix with music (edit CUES in mix.py), word timings.
mkdir -p audio
python3 voice.py narrato_voice_base.py "$MODEL" "$VOICES" audio
python3 mix.py
python3 words.py

# 3. Frames (Playwright + Chromium) and the MP4, loudness for Instagram/TikTok.
rm -rf frames
node shoot.cjs all
ffmpeg -y -loglevel error -framerate 30 -i frames/f%04d.jpg -i mix.wav -c:v libx264 -profile:v high -pix_fmt yuv420p \
  -crf 18 -preset slow -af loudnorm=I=-14:TP=-1.5:LRA=11 -c:a aac -b:a 192k -ar 48000 -movflags +faststart -shortest Narrato-reel.mp4
echo "Made $(pwd)/Narrato-reel.mp4"
