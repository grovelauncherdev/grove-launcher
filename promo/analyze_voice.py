import os, subprocess, wave, json
import numpy as np
import imageio_ffmpeg

ROOT = r"C:\Users\yapesdalisik\Documents\games\grove-launcher\promo"
FFMPEG = imageio_ffmpeg.get_ffmpeg_exe()
SR = 48000
WORK = os.path.join(ROOT, "build", "voicecheck")
os.makedirs(WORK, exist_ok=True)

def decode(src, dst):
    subprocess.run([FFMPEG, "-y", "-loglevel", "error", "-i", src, "-ac", "1", "-ar", str(SR), "-c:a", "pcm_s16le", dst], check=True)

def read_wav(path):
    with wave.open(path, "rb") as a:
        data = np.frombuffer(a.readframes(a.getnframes()), dtype=np.int16)
    return data.astype(np.float32) / 32768.0

def analyze(n):
    src = os.path.join(ROOT, "audio-new", f"{n}.mp3")
    dst = os.path.join(WORK, f"{n}.wav")
    decode(src, dst)
    x = read_wav(dst)
    total = len(x) / SR
    win = int(0.02 * SR)
    frames = len(x) // win
    env = np.sqrt((x[:frames*win].reshape(frames, win) ** 2).mean(axis=1))
    peak = env.max()
    thr = peak * 0.02
    voiced = env > thr
    idx = np.where(voiced)[0]
    first = idx[0] * 0.02
    last = (idx[-1] + 1) * 0.02
    # internal silences
    sil = []
    i = 0
    while i < frames:
        if not voiced[i]:
            j = i
            while j < frames and not voiced[j]:
                j += 1
            d = (j - i) * 0.02
            if d >= 0.20:
                sil.append((round(i*0.02, 2), round(j*0.02, 2), round(d, 2)))
            i = j
        else:
            i += 1
    print(f"{n}: total={total:.3f} lead={first:.3f} trail={total-last:.3f} speech={last-first:.3f}")
    print("   silences:", sil)
    return {"n": n, "total": total, "lead": first, "trail": total - last, "speech": last - first, "silences": sil}

out = [analyze(n) for n in ["01","02","03","04","05","06","07"]]
with open(os.path.join(WORK, "analysis.json"), "w", encoding="utf-8") as f:
    json.dump(out, f, ensure_ascii=False, indent=2)
