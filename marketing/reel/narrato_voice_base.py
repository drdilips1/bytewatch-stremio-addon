"""Sample clips for Narrato's proposed "Expressive reading": the same passage read plain (as Narrato reads
today, one voice) and expressive (pauses, pace and loudness shaped by emotional cues). Copied voices with
Narrato's settings (seed, temperature 0.6, 5 steps, the "Well." lead-in cut off, second takes for doubtful
lines). Usage: python3 make_clips.py <pocket model dir> <voices dir> <out dir> reader [reader...]"""
import re
import sys

import numpy as np
import sherpa_onnx
import soundfile as sf
from audiotsm import wsola
from audiotsm.io.array import ArrayReader, ArrayWriter

MODEL, VOICES, OUT = sys.argv[1:4]
READERS = sys.argv[4:]
SEEDS = {"daniel": (20604, 740), "lily": (90538, 700), "henry": (54287, 900), "grace": (34312, 480),
         "theo": (31800, 740), "maya": (56628, 720), "sophie": (92620, 700), "ava": (97744, 760),
         "jack": (81386, 520), "arthur": (57008, 840)}

# The passage, in the pieces Narrato reads (quotes on their own, short lines joined), each with the emotion
# the cues give it and whether a paragraph ends after it. Labels: calm, question, whisper, sad, fear, angry,
# excited, warm.
PIECES = [
    ("The storm had passed by the time Anna reached the cottage.", "calm", False),
    ("The door was open.", "calm", True),
    ("Is anyone here?", "question", False),
    ("she asked quietly.", "whisper", True),
    ("From the dark corner came a small voice.", "calm", False),
    ("I'm here, whispered Tom.", "whisper", False),
    ("Please don't be angry.", "fear", True),
    ("Anna knelt beside him.", "calm", False),
    ("Angry? Oh, Tom, I was so frightened, she said, and her voice shook.", "sad", False),
    ("I thought I had lost you.", "sad", True),
    ("Tom began to sob.", "sad", False),
    ("I only wanted to find the dog. I'm sorry. I'm so sorry.", "sad", True),
    ("Then the door banged open.", "calm", False),
    ("Where is that boy? shouted their father.", "angry", False),
    ("Do you know what time it is?", "angry", True),
    ("Father, he's safe, Anna cried.", "excited", False),
    ("He's safe, and he found Rex!", "excited", True),
    ("For a moment nobody spoke.", "calm", False),
    ("Then their father laughed, a big, tired laugh.", "warm", False),
    ("Well, he said, then I suppose we can all go home.", "warm", True),
]

# What each emotion does: extra pause before (s), pace (1 = as made; <1 slower), loudness (dB), pause after scale.
STYLE = {
    "calm": (0.0, 1.00, 0.0, 1.0),
    "question": (0.0, 1.00, 0.0, 1.0),
    "whisper": (0.15, 0.95, -5.0, 1.15),
    "sad": (0.25, 0.93, -2.5, 1.3),
    "fear": (0.10, 1.03, -1.5, 0.9),
    "angry": (0.0, 1.05, 2.0, 0.75),
    "excited": (0.0, 1.05, 1.0, 0.8),
    "warm": (0.1, 0.97, 0.0, 1.1),
}

RATE = 24000


def end_on_pause(x, rate):
    frame = max(1, rate // 50)
    n = len(x) // frame
    db = np.array([20 * np.log10(np.sqrt(np.mean(x[f * frame:(f + 1) * frame] ** 2)) + 1e-12) for f in range(n)])
    last = np.where(db > db.max() - 35)[0][-1]
    end = (last + 1) * frame
    out = np.zeros(end + rate * 8 // 100, dtype=np.float32)
    out[:end] = x[:end]
    fade = min(rate // 50, end)
    out[end - fade:end] *= np.linspace(1, 0, fade)
    return out


def after_lead_in(x, rate):
    frame = rate // 100
    n = len(x) // frame
    if n < 40:
        return None
    rms = np.array([np.sqrt(np.mean(x[f * frame:(f + 1) * frame] ** 2)) for f in range(n)])
    loud = np.sort(rms)[min(n - 1, int(n * 0.9))]
    onset = next((f for f in range(n - 12) if np.sum(rms[f:f + 12] > loud * 0.2) >= 10), None)
    if onset is None:
        return None
    quiet = loud * 0.06
    f = onset + 15
    while f < min(n, 160):
        if rms[f] < quiet:
            e = f
            while e < n and rms[e] < quiet:
                e += 1
            if e - f >= 9:
                after = np.sum(rms[e:min(n, e + 30)] > loud * 0.2)
                return max(0, e - 3) * frame if after >= 5 else None
            f = e
        else:
            f += 1
    return None


def trim(x, rate):
    """Leading and trailing silence off (about -40 dB), as Narrato's player does."""
    a = np.abs(x)
    idx = np.where(a > 330 / 32768)[0]
    if len(idx) == 0:
        return x
    return x[max(0, idx[0] - rate // 100):min(len(x), idx[-1] + rate // 50)]


def level(x, target=0.08):
    voiced = x[np.abs(x) > 0.01]
    rms = np.sqrt(np.mean(voiced ** 2)) if len(voiced) else 0
    return x * (target / rms) if rms > 0 else x


def prepare(t):
    s = t.strip().replace(";", ",")
    s = re.sub(r"!\s+(?=[a-z])", ", ", s)
    s = s[0].upper() + s[1:]
    if not re.search(r"[.!?…]$", s):
        s += "."
    if len(s.split()) < 5:
        s = " " * 8 + s
    return s


def expected(text):
    return 0.3 + len(text) / 13.0


def risky(text):
    return len([w for w in text.split() if re.search(r"\w", w)]) <= 4


def make_engine():
    cfg = sherpa_onnx.OfflineTtsConfig(
        model=sherpa_onnx.OfflineTtsModelConfig(
            pocket=sherpa_onnx.OfflineTtsPocketModelConfig(
                lm_flow=f"{MODEL}/lm_flow.int8.onnx", lm_main=f"{MODEL}/lm_main.int8.onnx",
                encoder=f"{MODEL}/encoder.onnx", decoder=f"{MODEL}/decoder.int8.onnx",
                text_conditioner=f"{MODEL}/text_conditioner.onnx", vocab_json=f"{MODEL}/vocab.json",
                token_scores_json=f"{MODEL}/token_scores.json"),
            num_threads=4),
        silence_scale=1.0)
    return sherpa_onnx.OfflineTts(cfg)


def speak(tts, ref, seed, text):
    hears = (len(ref) + RATE - 1) // RATE
    spoken = prepare(text)
    trimmed = spoken.strip()
    max_frames = min(400, max(25, int(len(trimmed) * 1.15 + 15)))

    def gen(say, sd, extra=0):
        g = sherpa_onnx.GenerationConfig()
        g.reference_audio = ref.tolist()
        g.reference_sample_rate = RATE
        g.num_steps = 5
        g.silence_scale = 1.0
        g.extra = {"seed": str(sd), "max_reference_audio_len": str(hears), "temperature": "0.6", "chunk_size": "15",
                   "max_frames": str(max_frames + extra), "frames_after_eos": "2"}
        a = tts.generate(say, g)
        return np.array(a.samples, dtype=np.float32), a.sample_rate

    def take(sd):
        led, sr = gen(" " * 8 + "Well. " + trimmed, sd, 12)
        cut = after_lead_in(led, sr)
        return (led[cut:], sr) if cut is not None else gen(spoken, sd)

    best = take(seed)
    secs = lambda a: len(a[0]) / a[1]
    ratio = secs(best) / expected(trimmed)
    if risky(trimmed) or not (0.6 <= ratio <= 1.75):
        second = take(seed + 7919)
        if abs(np.log(secs(second) / expected(trimmed))) < abs(np.log(secs(best) / expected(trimmed))):
            best = second
    x, sr = best
    if sr != RATE:
        raise SystemExit(f"unexpected rate {sr}")
    return level(trim(x, RATE))


def stretch(x, speed):
    if abs(speed - 1) < 0.005:
        return x
    w = ArrayWriter(channels=1)
    wsola(channels=1, speed=speed).run(ArrayReader(x.reshape(1, -1)), w)
    return w.data[0].astype(np.float32)


def fade(x, ms=12):
    n = min(len(x) // 2, RATE * ms // 1000)
    x = x.copy()
    x[:n] *= np.linspace(0, 1, n)
    x[-n:] *= np.linspace(1, 0, n)
    return x


def render(pieces, pause_ms, expressive):
    out = [np.zeros(RATE // 3, dtype=np.float32)]
    for audio, emotion, para_end in pieces:
        before, pace, gain_db, after_scale = STYLE[emotion] if expressive else (0.0, 1.0, 0.0, 1.0)
        a = fade(stretch(audio, pace) * (10 ** (gain_db / 20)))
        gap = (pause_ms * (2 if para_end else 1)) / 1000 * after_scale
        out += [np.zeros(int(before * RATE), dtype=np.float32), a, np.zeros(int(gap * RATE), dtype=np.float32)]
    x = np.concatenate(out)
    return np.clip(x / max(1.0, np.abs(x).max() / 0.95), -1, 1)


def main():
    tts = make_engine()
    for reader in READERS:
        seed, pause = SEEDS[reader]
        ref, sr = sf.read(f"{VOICES}/{reader}.wav", dtype="float32")
        assert sr == RATE
        ref = end_on_pause(ref[: 30 * RATE - RATE // 10], RATE)
        made = []
        for text, emotion, para_end in PIECES:
            made.append((speak(tts, ref, seed, text), emotion, para_end))
            print(reader, "·", text[:40], flush=True)
        for mode in ("plain", "expressive"):
            sf.write(f"{OUT}/{reader}-{mode}.wav", render(made, pause, mode == "expressive"), RATE)


main()
