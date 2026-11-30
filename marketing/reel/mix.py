import json, numpy as np, soundfile as sf
R = 48000
def load(k):
    x, sr = sf.read(f"audio/{k}.wav", dtype="float32")
    t = np.arange(int(len(x) * R / sr)) / R
    return np.interp(t, np.arange(len(x)) / sr, x).astype(np.float32)
# when each line starts (s)
CUES = [("hook", 0.5), ("intro", 2.5), ("demo", 8.9), ("offline", 16.2), ("tap", 19.6),
        ("voices", 22.5), ("voice2", 24.5), ("voice3", 27.0), ("medical", 28.8), ("cta", 32.1)]
TOTAL = 36.0
N = int(TOTAL * R)
voice = np.zeros(N, np.float32)
timing = {}
for k, t0 in CUES:
    a = load(k); i = int(t0 * R)
    voice[i:i + len(a)] += a * 0.95
    timing[k] = [t0, round(t0 + len(a) / R, 3)]
json.dump(timing, open("timing.json", "w"), indent=1)

# Soft music bed: warm pad chords (Cmaj7 – Am7 – Fmaj7 – G6), 4 s each, plus gentle bell notes.
t = np.arange(N) / R
def note(m): return 440 * 2 ** ((m - 69) / 12)
chords = [[48, 55, 64, 71], [45, 52, 60, 67], [41, 48, 57, 64], [43, 50, 59, 64]]
pad = np.zeros(N, np.float32)
L = 4.0
for c in range(int(TOTAL / L) + 1):
    s0 = c * L; seg = (t >= s0 - 0.6) & (t < s0 + L + 1.2)
    tt = t[seg] - s0
    env = np.clip((tt + 0.6) / 1.2, 0, 1) * np.clip((L + 1.2 - tt) / 1.8, 0, 1)
    for m in chords[c % 4]:
        f = note(m)
        w = sum(np.sin(2 * np.pi * f * h * t[seg] + h) / h ** 1.8 for h in (1, 2, 3)) \
            + 0.5 * np.sin(2 * np.pi * f * 1.003 * t[seg])
        pad[seg] += (w * env * 0.05).astype(np.float32)
bells = np.zeros(N, np.float32)
arp = [72, 76, 79, 83, 81, 76, 77, 74]
for i in range(int(TOTAL / 1.0)):
    s0 = i * 1.0 + 0.0; m = arp[i % 8] + (0 if (i // 8) % 2 == 0 else -5)
    seg = (t >= s0) & (t < s0 + 2.5); tt = t[seg] - s0
    bells[seg] += (np.sin(2 * np.pi * note(m) * tt) * np.exp(-tt * 2.2) * 0.035
                   + np.sin(2 * np.pi * note(m) * 2 * tt) * np.exp(-tt * 4) * 0.01).astype(np.float32)
music = pad + bells
# a simple low-pass to soften
k = 6
music = np.convolve(music, np.ones(k) / k, mode="same").astype(np.float32)
# duck under the voice
venv = np.convolve(np.abs(voice), np.ones(int(0.25 * R)) / (0.25 * R), mode="same")
duck = 1 - 0.6 * np.clip(venv / 0.02, 0, 1)
music *= duck
fade = np.clip(t / 1.0, 0, 1) * np.clip((TOTAL - t) / 2.0, 0, 1)
music *= fade * 0.8
mix = voice + music
mix /= max(1.0, np.abs(mix).max() / 0.97)
sf.write("mix.wav", np.stack([mix, mix], 1), R)
print(json.dumps(timing))
