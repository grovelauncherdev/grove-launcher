"""Generate a quiet, code-synthesised ambient bed for the Grove promo.

48 kHz stereo, 46.5 s. No samples, no AI: just oscillators, noise and envelopes.
Output: build/music.wav
"""
import wave
import numpy as np

SR = 48000
DUR = 46.5
N = int(SR * DUR)
rng = np.random.default_rng(20261202)

BPM = 84.0
BEAT = 60.0 / BPM
BAR = BEAT * 4.0

# ---------------------------------------------------------------- utilities

def adsr(n, attack, release, curve=1.6):
    e = np.ones(n, dtype=np.float64)
    a = min(n, int(attack * SR))
    r = min(n, int(release * SR))
    if a > 1:
        e[:a] = np.linspace(0.0, 1.0, a) ** curve
    if r > 1:
        e[-r:] *= np.linspace(1.0, 0.0, r) ** curve
    return e


def note(freq, n, harmonics=(1.0, 0.32, 0.14, 0.06), detune=0.0, phase=0.0):
    t = np.arange(n, dtype=np.float64) / SR
    f = freq * (1.0 + detune)
    out = np.zeros(n, dtype=np.float64)
    for k, amp in enumerate(harmonics, start=1):
        out += amp * np.sin(2 * np.pi * f * k * t + phase * k)
    return out


def pan_gains(p):
    p = np.clip(p, -1.0, 1.0)
    ang = (p + 1.0) * np.pi / 4.0
    return np.cos(ang), np.sin(ang)


def fft_filter(x, lo=None, hi=None, order=2):
    n = len(x)
    X = np.fft.rfft(x)
    f = np.fft.rfftfreq(n, 1.0 / SR)
    mask = np.ones_like(f)
    if lo:
        mask *= 1.0 / (1.0 + (lo / np.maximum(f, 1.0)) ** (2 * order))
    if hi:
        mask *= 1.0 / (1.0 + (f / hi) ** (2 * order))
    return np.fft.irfft(X * mask, n)


def convolve_fft(x, ir):
    n = len(x) + len(ir) - 1
    nfft = 1 << (n - 1).bit_length()
    y = np.fft.irfft(np.fft.rfft(x, nfft) * np.fft.rfft(ir, nfft), nfft)
    return y[:len(x)]


def make_ir(seconds=1.9, decay=3.0, seed=7):
    n = int(seconds * SR)
    r = np.random.default_rng(seed)
    t = np.arange(n, dtype=np.float64) / SR
    ir = r.normal(0.0, 1.0, n) * np.exp(-decay * t)
    fade = int(0.012 * SR)
    ir[:fade] *= np.linspace(0.0, 1.0, fade)
    ir /= np.sqrt((ir ** 2).sum())
    return ir


def add(buf, start, sig):
    i = int(round(start * SR))
    if i < 0:
        sig = sig[-i:]
        i = 0
    if i >= len(buf) or len(sig) == 0:
        return
    j = min(len(buf), i + len(sig))
    buf[i:j] += sig[:j - i]


# ---------------------------------------------------------------- harmony

# A minor 9 / F major 9 / C major 9 / G 6-9, one bar each
CHORDS = [
    # root, pad notes, arp pool
    dict(bass=55.00, pad=[220.00, 329.63, 392.00, 493.88, 523.25],
         arp=[440.00, 659.25, 783.99, 987.77, 523.25]),
    dict(bass=43.65, pad=[174.61, 261.63, 329.63, 392.00, 440.00],
         arp=[349.23, 523.25, 659.25, 783.99, 440.00]),
    dict(bass=65.41, pad=[261.63, 392.00, 493.88, 587.33, 659.25],
         arp=[523.25, 783.99, 987.77, 1174.66, 659.25]),
    dict(bass=49.00, pad=[196.00, 293.66, 329.63, 440.00, 493.88],
         arp=[392.00, 587.33, 659.25, 880.00, 493.88]),
]

padL = np.zeros(N)
padR = np.zeros(N)
bass = np.zeros(N)
arp = np.zeros(N)
shimmerL = np.zeros(N)
shimmerR = np.zeros(N)

# Pads: two detuned voices per note, spread across the stereo field.
for bar_i in range(int(np.ceil(DUR / BAR)) + 1):
    chord = CHORDS[bar_i % 4]
    start = bar_i * BAR - 0.06
    length = BAR + 1.9
    n = int(length * SR)
    for j, freq in enumerate(chord['pad']):
        for k, (det, amp, p) in enumerate(((0.0016, 1.0, -0.65 + 0.32 * j),
                                           (-0.0019, 0.8, 0.55 - 0.22 * j))):
            sig = note(freq, n, detune=det, phase=rng.uniform(0, 6.28))
            sig *= adsr(n, 0.95 + 0.08 * j, 1.55) * amp * 0.030
            # slow chorus movement
            t = np.arange(n) / SR
            sig *= 1.0 + 0.10 * np.sin(2 * np.pi * (0.07 + 0.011 * j) * t + j)
            gl, gr = pan_gains(p)
            add(padL, start, sig * gl)
            add(padR, start, sig * gr)

    # shimmer: two octaves above, very quiet
    for j, freq in enumerate(chord['pad'][1:4]):
        n2 = int((BAR + 1.2) * SR)
        sig = note(freq * 4.0, n2, harmonics=(1.0, 0.12), detune=0.0012)
        sig *= adsr(n2, 1.2, 1.4) * 0.0042
        t = np.arange(n2) / SR
        sig *= 1.0 + 0.5 * np.sin(2 * np.pi * 0.09 * t + j * 1.7)
        gl, gr = pan_gains(-0.4 + 0.4 * j)
        add(shimmerL, start, sig * gl)
        add(shimmerR, start, sig * gr)

    # bass: root, one octave below the pad root
    nb = int((BAR + 0.5) * SR)
    b = note(chord['bass'], nb, harmonics=(1.0, 0.18, 0.05))
    b *= adsr(nb, 0.35, 0.7, 1.2) * 0.055
    add(bass, start + 0.03, b)

# Arpeggio: eighth notes, low velocity, gentle ping-pong delay.
step = 0
tcur = 0.0
while tcur < DUR - 0.4:
    bar_i = int(tcur // BAR)
    chord = CHORDS[bar_i % 4]
    pool = chord['arp']
    pattern = [0, 2, 4, 1, 3, 2, 0, 1]
    idx = pattern[step % 8]
    freq = pool[idx]
    n = int(0.9 * SR)
    sig = note(freq, n, harmonics=(1.0, 0.22, 0.07), detune=0.0008)
    t = np.arange(n) / SR
    sig *= np.exp(-t / 0.32) * (1.0 - np.exp(-t / 0.004))
    vel = [0.62, 0.38, 0.52, 0.34, 0.58, 0.42, 0.48, 0.36][step % 8]
    sig *= vel * 0.020
    add(arp, tcur, sig)
    step += 1
    tcur += BEAT / 2.0

# ping-pong delay on the arp
d = int(BEAT * 0.375 * SR)
arpL = arp.copy()
arpR = np.zeros(N)
for k in range(1, 5):
    sh = d * k
    g = 0.26 ** k
    if sh >= N:
        break
    if k % 2:
        arpR[sh:] += arp[:-sh] * g
    else:
        arpL[sh:] += arp[:-sh] * g * 0.8

# ---------------------------------------------------------------- texture

noiseL = rng.normal(0.0, 1.0, N)
noiseR = rng.normal(0.0, 1.0, N)
noiseL = fft_filter(noiseL, lo=260.0, hi=2400.0)
noiseR = fft_filter(noiseR, lo=260.0, hi=2400.0)
tt = np.arange(N) / SR
noiseL *= 0.0042 * (0.55 + 0.45 * np.sin(2 * np.pi * 0.061 * tt + 0.4))
noiseR *= 0.0042 * (0.55 + 0.45 * np.sin(2 * np.pi * 0.053 * tt + 2.1))

# ---------------------------------------------------------------- reverb

irL = make_ir(1.9, 3.0, 7)
irR = make_ir(1.9, 3.0, 11)

padL_f = fft_filter(padL, lo=90.0, hi=2400.0)
padR_f = fft_filter(padR, lo=90.0, hi=2400.0)
shimL_f = fft_filter(shimmerL, lo=300.0, hi=6000.0)
shimR_f = fft_filter(shimmerR, lo=300.0, hi=6000.0)
bass_f = fft_filter(bass, hi=220.0)
arpL_f = fft_filter(arpL, lo=300.0, hi=5200.0)
arpR_f = fft_filter(arpR, lo=300.0, hi=5200.0)

sendL = padL_f * 0.42 + shimL_f * 0.55 + arpL_f * 0.55 + noiseL * 0.4
sendR = padR_f * 0.42 + shimR_f * 0.55 + arpR_f * 0.55 + noiseR * 0.4
wetL = convolve_fft(sendL, irL) * 0.30
wetR = convolve_fft(sendR, irR) * 0.30

musicL = padL_f * 0.85 + shimL_f + arpL_f + noiseL + bass_f + wetL
musicR = padR_f * 0.85 + shimR_f + arpR_f + noiseR + bass_f + wetR

# ---------------------------------------------------------------- voice duck

with wave.open('build/voice.wav', 'rb') as w:
    voice = np.frombuffer(w.readframes(w.getnframes()), dtype=np.int16).astype(np.float64) / 32768.0

# 20 ms RMS envelope, then asymmetric smoothing
win = int(0.02 * SR)
pad = (-len(voice)) % win
v = np.pad(voice, (0, pad))
env = np.sqrt((v.reshape(-1, win) ** 2).mean(axis=1))
env = np.repeat(env, win)[:len(voice)]
env = env / (env.max() + 1e-9)
# smooth envelope (20 ms frame rate) with a soft 160 ms window
k = np.hanning(9)
k /= k.sum()
sm = np.convolve(env, k, mode='same')
sm = np.interp(np.arange(N), np.arange(len(sm)) * win, sm)
duck = 10.0 ** (-3.2 * sm / 20.0)
musicL *= duck
musicR *= duck

# ---------------------------------------------------------------- mix

# level the bed to roughly -29 dBFS RMS, then sit it under the voice
rms = np.sqrt((musicL ** 2 + musicR ** 2).mean() / 2.0)
musicL *= 0.032 / (rms + 1e-9)
musicR *= 0.032 / (rms + 1e-9)

# gentle fade in/out
fade_in = int(2.2 * SR)
fade_out = int(3.0 * SR)
musicL[:fade_in] *= np.linspace(0, 1, fade_in) ** 1.5
musicR[:fade_in] *= np.linspace(0, 1, fade_in) ** 1.5
musicL[-fade_out:] *= np.linspace(1, 0, fade_out) ** 1.4
musicR[-fade_out:] *= np.linspace(1, 0, fade_out) ** 1.4

mixL = voice * 0.94 + musicL
mixR = voice * 0.94 + musicR
peak = max(np.abs(mixL).max(), np.abs(mixR).max())
gain = 0.91 / peak
mixL *= gain
mixR *= gain

stereo = np.stack([mixL, mixR], axis=1)
pcm = np.clip(stereo * 32767.0, -32768, 32767).astype(np.int16)
with wave.open('build/mix.wav', 'wb') as w:
    w.setnchannels(2)
    w.setsampwidth(2)
    w.setframerate(SR)
    w.writeframes(pcm.tobytes())

# music-only reference for inspection
music = np.stack([musicL, musicR], axis=1)
music_pcm = np.clip(music / max(np.abs(music).max(), 1e-9) * 0.7 * 32767, -32768, 32767).astype(np.int16)
with wave.open('build/music-preview.wav', 'wb') as w:
    w.setnchannels(2)
    w.setsampwidth(2)
    w.setframerate(SR)
    w.writeframes(music_pcm.tobytes())

print('music rms', round(float(np.sqrt((music ** 2).mean())), 5))
print('mix peak', round(float(peak * gain), 3), 'dur', len(pcm) / SR)
