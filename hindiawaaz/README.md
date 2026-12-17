# Hindi Awaaz

Standalone Android app (`com.hindiawaaz.app`): copy a voice from a Hindi sample (record or import), type or
paste a Hindi script, hear it in the copied voice, save it as M4A with captions (.srt), share both.

- Engine: Jugnu Pocket TTS Lite by altslate labs (CC BY 4.0), converted for sherpa-onnx 1.13.8; a one-time
  ~115 MB download from the `p2a-voices` release. Noise removal: GTCRN (bundled).
- Built from Paper to Audio's copied-voice code (Hindi was in 6.9, removed in 6.9.2).
- Text rules the engine needs (see `HindiText.kt`): nukta letters split, । ॥ as ".", numbers as Hindi words,
  one sentence at a time.
- CI: `.github/workflows/hindiawaaz-android.yml` (pushes to `claude/hindi-awaaz` touching `hindiawaaz/`,
  skipped when the last commit has `[skip ci]`). Publishes `HindiAwaaz.apk` to the `hindiawaaz-apk` release.
- Signing: its own key via secrets `HINDIAWAAZ_KEYSTORE_B64`, `HINDIAWAAZ_KEYSTORE_PASSWORD`,
  `HINDIAWAAZ_KEY_ALIAS`; without them, a debug key.
