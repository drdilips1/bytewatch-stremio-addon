# Paper to Audio – ideas and next steps

Ideas from the user and open follow-ups. Newest first; move items to the handoff notes when done.

## Done, waiting for "Build"
- Saving with a Microsoft voice: a line it returns no audio for is left out (and counted) instead of failing the whole file at 99%; more than 3 such lines stops with a clear "stopped answering" message.
- Captions: long sentences split into even halves (no one-word captions like "idea." flashing for 0.3 s).

## Done in 6.9.19
- Captions: every saved audio file (Script to audio's Download, Save as an audio file) gets a matching .srt in Downloads (exact sentence times, 2 lines of ~42 chars); ⋮ menu → Share the audio and captions.

## Done in 6.9.18
- Speed button: 0.6, 0.7, 0.8, 0.9× added. Saved audio files follow the chosen speed (copied voices and Supertonic were saved at the voice's own pace whatever the setting).
- "Save as an audio file" also in the player's ⋮ menu (was only under Voice & options → Download); hint text says Downloads, not Music.

## Done
- 6.9.17: Script to audio (Library → Add): paste a script up to 20 min, Listen or Download (one audio file in Downloads).

## Copied voices
- Emotional character on the iPhone app (Android has `Emotion.kt` since 6.9.15).
- Mood recordings: 3-4 extra short samples per voice (happy, sad, angry, whisper) picked per line – the
  strongest real emotion; needs recordings (own voices only; the readers have none).
- AI marks each line's emotion once per chapter (like character genders), then the voice is shaped.
- An "expressive ↔ steady" slider per voice (engine temperature).
- Emotion cue in a neighbouring sentence ("…" She was crying.) is not picked up yet.
- "a choose" stray sound in the old voice sample: not reproduced with the readers (6.9.16 rewrote the
  sample); ask which voice if it comes back.

## Battery
- Check whether the overnight charging job (PowerWise) actually prepared audio on the user's phone, if
  Paper to Audio still drains more than Narrato with copied voices after 6.9.15.

## iPhone app
- Not built since 1.0.6: copied-voice fixes (split repeats, "Right." warm-up, pause cut, treble match) are in
  the code, waiting for "Build iOS".
- Still missing vs Android: AI (Ask the book, summaries), saving audiobook files, Drive sync, copied-voice
  recording, many settings – one at a time, tested on the iPad.

## Other
- Oracle Cloud server (voices on a server for low-end phones): nothing built.
