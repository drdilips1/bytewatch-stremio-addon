"""Word timings (for the highlighted reading and the badges), from the voice clips' pauses. Writes timing.js."""
import json, numpy as np, soundfile as sf

def words_timing(key, clauses):
    x, sr = sf.read(f"audio/{key}.wav"); fr = sr // 100; n = len(x) // fr
    v = np.array([np.sqrt(np.mean(x[i*fr:(i+1)*fr]**2)) for i in range(n)]) > 0.008
    on = np.where(v)[0]; first, last = on[0], on[-1]
    gaps = []; i = first
    while i < last:
        if not v[i]:
            j = i
            while j < last and not v[j]: j += 1
            gaps.append((j - i, i, j)); i = j
        else: i += 1
    gaps = sorted(sorted(gaps, reverse=True)[:len(clauses) - 1], key=lambda g: g[1])
    bounds = [first] + [x for g in gaps for x in (g[1], g[2])] + [last]
    out = []
    for c, text in enumerate(clauses):
        s, e = bounds[2*c] / 100, bounds[2*c+1] / 100
        ws = text.split(); tot = sum(len(w) + 1 for w in ws); acc = 0
        for w in ws:
            out.append([w, float(round(s + (e - s) * acc / tot, 3))]); acc += len(w) + 1
    return out

T = json.load(open("timing.json"))
for key, clauses in [("demo", ["It is a truth universally acknowledged,", "that a single man in possession of a good fortune,", "must be in want of a wife."]),
                     ("offline", ["It works offline, with no account and no cloud."])]:
    ws = words_timing(key, clauses)
    for w in ws: w[1] = round(w[1] + T[key][0], 3)
    T[key + "_words"] = ws
json.dump(T, open("timing.json", "w"))
open("timing.js", "w").write("const T=" + json.dumps(T) + ";")
