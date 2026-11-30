# Narrato reel template (Instagram Reels / TikTok)

Makes a 36-second vertical video (1080×1920, MP4) voiced by Narrato's own readers, with a music bed made in
code (no copyright issues) and burned-in subtitles. First made 30 Nov 2026.

    ./make.sh                 # everything: engine, voices, mix, frames, MP4 (about 10 minutes)
    ONLY=hook,cta ./make.sh   # remake only those voice lines

What to edit for a new video:
- `voice.py` — `LINES`: who says what (reader, key, text). **Keep each line one flowing sentence**: a very
  short sentence said alone ("Hello.") can come out repeated, the same reason the app joins short lines.
- `mix.py` — `CUES`: when each line starts, and `TOTAL` length.
- `reel.html` — the scenes. `SC` holds each scene's time window; `CAPS` the subtitles; `render(t)` the motion.
  Scene timings must sit around the `CUES`.
- `words.py` — which lines get word-by-word timing (the highlighted reading).

Check a few frames before the full render: `node shoot.cjs test 1.5 12 25` writes `test_<t>.jpg`.

Rules kept: only claims the app really makes (medical examples come from `Speech.kt`); public-domain text
only (Austen, Shelley); in-video text isn't clickable, so the store link goes in the profile ("link in bio").
Store link: https://play.google.com/store/apps/details?id=com.narrato.reader
