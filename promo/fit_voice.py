"""Fit the new narrator voice into the 46.5 s scene timeline.

Source: audio/NN.mp3 (Fish Audio "Молодой Русский Рассказчик").
Each line is trimmed to its speech, gently time-stretched into its scene
window, and written to build/voice.wav, then the waveform levels are rebuilt.
"""

import json
import os
import subprocess
import wave

import imageio_ffmpeg
import numpy as np

ROOT = os.path.dirname(os.path.abspath(__file__))
FFMPEG = imageio_ffmpeg.get_ffmpeg_exe()
SR = 48000
TOTAL = 46.5

# start/dur = voice window on the scene timeline; parts = speech slice in the
# source file (trimmed at the detected leading/trailing silence).
SEGMENTS = [
    {"n": "01", "start": 0.550, "dur": 5.750, "parts": [(0.100, 7.525)]},
    {"n": "02", "start": 6.437, "dur": 7.802, "parts": [(0.100, 7.640)]},
    {"n": "03", "start": 14.389, "dur": 8.093, "parts": [(0.100, 7.020)]},
    {"n": "07", "start": 22.550, "dur": 6.350, "parts": [(0.040, 7.580)]},
    {"n": "04", "start": 29.032, "dur": 6.626, "parts": [(0.080, 7.820)]},
    {"n": "05", "start": 35.808, "dur": 7.201, "parts": [(0.000, 6.740)]},
    {"n": "06", "start": 43.100, "dur": 2.900, "parts": [(0.100, 3.420)]},
]


def read_wav(path):
    with wave.open(path, "rb") as audio:
        if audio.getnchannels() != 1 or audio.getsampwidth() != 2:
            raise RuntimeError(f"Unexpected WAV format: {path}")
        rate = audio.getframerate()
        data = np.frombuffer(audio.readframes(audio.getnframes()), dtype=np.int16)
    return rate, data.astype(np.float32) / 32768.0


def render_part(source, start, end, tempo, out_path):
    subprocess.run(
        [
            FFMPEG, "-y", "-loglevel", "error",
            "-i", source,
            "-af", f"atrim=start={start:.4f}:end={end:.4f},atempo={tempo:.6f}",
            "-ac", "1", "-ar", str(SR), "-c:a", "pcm_s16le",
            out_path,
        ],
        check=True,
    )
    return read_wav(out_path)[1]


def fade_edges(samples, ms=6):
    n = int(SR * ms / 1000)
    if len(samples) < 2 * n:
        return samples
    ramp = np.linspace(0.0, 1.0, n, dtype=np.float32)
    samples[:n] *= ramp
    samples[-n:] *= ramp[::-1]
    return samples


def main():
    work = os.path.join(ROOT, "build", "voice", "fitted")
    os.makedirs(work, exist_ok=True)

    track = np.zeros(int(TOTAL * SR), dtype=np.float32)
    report = []

    for seg in SEGMENTS:
        source = os.path.join(ROOT, "audio", f"{seg['n']}.mp3")
        speech = sum(b - a for a, b in seg["parts"])
        tempo = speech / seg["dur"]

        pieces = []
        for i, (a, b) in enumerate(seg["parts"]):
            piece = render_part(source, a, b, tempo, os.path.join(work, f"{seg['n']}-{i}.wav"))
            pieces.append(fade_edges(piece))

        segment = np.concatenate(pieces)
        target = int(round(seg["dur"] * SR))
        if len(segment) < target:
            segment = np.pad(segment, (0, target - len(segment)))
        elif len(segment) > target:
            over = len(segment) - target
            if over <= int(0.12 * SR):
                segment = segment[:target]
            else:
                raise RuntimeError(f"segment {seg['n']} overruns by {over / SR:.3f}s")

        start = int(round(seg["start"] * SR))
        track[start:start + target] += segment
        report.append((seg["n"], seg["start"], seg["start"] + seg["dur"], tempo))

    # Keep the same overall loudness as the previous voice track so the mix
    # balance with the music bed stays intact.
    rms = float(np.sqrt((track ** 2).mean()))
    track *= 0.1198 / (rms + 1e-9)
    peak = float(np.abs(track).max())
    if peak > 0.95:
        track *= 0.95 / peak

    pcm = np.clip(track * 32767.0, -32768, 32767).astype(np.int16)
    output = os.path.join(ROOT, "build", "voice.wav")
    with wave.open(output, "wb") as audio:
        audio.setnchannels(1)
        audio.setsampwidth(2)
        audio.setframerate(SR)
        audio.writeframes(pcm.tobytes())

    # Waveform levels for the intro and outro visualiser.
    frame = SR // 30
    frames = track[: int(TOTAL * SR)].reshape(-1, frame)
    fr = np.sqrt((frames ** 2).mean(axis=1))
    levels = (fr / (fr.max() + 1e-9)) ** 0.65
    with open(os.path.join(ROOT, "build", "levels.json"), "w", encoding="utf-8") as fh:
        json.dump([round(float(v), 4) for v in levels[: int(TOTAL * 30)]], fh)

    print(f"tempo/placement: {[(n, round(t, 3)) for n, _, _, t in report]}")
    print(f"rms {float(np.sqrt((track ** 2).mean())):.4f} peak {float(np.abs(track).max()):.3f} dur {len(track) / SR:.3f}")
    print(f"output {output}")


if __name__ == "__main__":
    main()
