import sys, numpy as np, soundfile as sf
src = open(sys.argv[1]).read().rsplit("\nmain()", 1)[0]
sys.argv = ["x", sys.argv[2], sys.argv[3], sys.argv[4]]
exec(src)
LINES = [
    ("maya", "hook", "Any book, read aloud to you."),
    ("maya", "intro", "This is Narrato, for your books, PDFs and articles, in a voice that sounds human."),
    ("henry", "demo", "It is a truth universally acknowledged, that a single man in possession of a good fortune, must be in want of a wife."),
    ("maya", "offline", "It works offline, with no account and no cloud."),
    ("maya", "tap", "Tap any paragraph, and it plays from there."),
    ("maya", "voices", "Then choose the voice you love the most."),
    ("daniel", "voice2", "Hi, I'm Daniel, and I could read to you."),
    ("lily", "voice3", "Or I could read to you instead."),
    ("maya", "medical", "Even medical papers are read the way doctors say them."),
    ("maya", "cta", "Try Narrato free on your iPhone with the link in bio, or get it on Google Play."),
]
tts = make_engine()
refs = {}
import os
ONLY=os.environ.get("ONLY","").split(",")
for who, key, text in LINES:
    if ONLY != [""] and key not in ONLY: continue
    if who not in refs:
        r, sr = sf.read(f"{VOICES}/{who}.wav", dtype="float32")
        refs[who] = end_on_pause(r[: 30 * RATE - RATE // 10], RATE)
    seed, _ = SEEDS[who]
    # longer lines: speak sentence by sentence, as Narrato does
    import re
    parts = [p for p in re.split(r"(?<=[.!?])\s+", text) if p]
    out = []
    for p in parts:
        out += [fade(speak(tts, refs[who], seed, p)), np.zeros(int(0.32 * RATE), np.float32)]
    x = np.concatenate(out[:-1])
    sf.write(f"{OUT}/{key}.wav", np.clip(x / max(1.0, np.abs(x).max() / 0.95), -1, 1), RATE)
    print(key, round(len(x) / RATE, 2), flush=True)
