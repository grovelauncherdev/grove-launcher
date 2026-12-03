import glob
import os
import subprocess
import wave

import imageio_ffmpeg

ROOT = os.path.dirname(os.path.abspath(__file__))
FFMPEG = imageio_ffmpeg.get_ffmpeg_exe()
TEMPO = float(os.environ.get("GROVE_PROMO_TEMPO", "1.14"))
LEAD_SECONDS = float(os.environ.get("GROVE_PROMO_LEAD", "0.8"))
GAP_SECONDS = float(os.environ.get("GROVE_PROMO_GAP", "0.15"))
TARGET_SECONDS = float(os.environ.get("GROVE_PROMO_LENGTH", "40.0"))
SAMPLE_RATE = 48000


def read_wav(path):
    with wave.open(path, "rb") as audio:
        if audio.getnchannels() != 1 or audio.getsampwidth() != 2:
            raise RuntimeError(f"Unexpected WAV format: {path}")
        return audio.getframerate(), audio.readframes(audio.getnframes())


def silence(seconds):
    return b"\x00\x00" * int(round(seconds * SAMPLE_RATE))


def main():
    parts_dir = os.path.join(ROOT, "build", "voice_parts")
    os.makedirs(parts_dir, exist_ok=True)
    parts = []
    total_speech = 0.0
    for source in sorted(glob.glob(os.path.join(ROOT, "audio", "*.mp3"))):
        name = os.path.splitext(os.path.basename(source))[0]
        target = os.path.join(parts_dir, f"{name}.wav")
        subprocess.run(
            [
                FFMPEG,
                "-y",
                "-loglevel",
                "error",
                "-i",
                source,
                "-af",
                f"atempo={TEMPO}",
                "-ac",
                "1",
                "-ar",
                str(SAMPLE_RATE),
                "-c:a",
                "pcm_s16le",
                target,
            ],
            check=True,
        )
        rate, frames = read_wav(target)
        duration = len(frames) / 2 / rate
        total_speech += duration
        parts.append((name, rate, frames))
        print(f"{name}: {duration:.3f}s")

    assembled = bytearray()
    assembled += silence(LEAD_SECONDS)
    for index, (name, rate, frames) in enumerate(parts):
        if index:
            assembled += silence(GAP_SECONDS)
        assembled += frames
    speech_end = LEAD_SECONDS + total_speech + GAP_SECONDS * (len(parts) - 1)
    final_duration = max(TARGET_SECONDS, speech_end + 0.2)
    assembled += silence(final_duration - speech_end)

    output = os.path.join(ROOT, "build", "voice.wav")
    with wave.open(output, "wb") as audio:
        audio.setnchannels(1)
        audio.setsampwidth(2)
        audio.setframerate(SAMPLE_RATE)
        audio.writeframes(bytes(assembled))

    print(f"SPEECH_END: {speech_end:.3f}s")
    print(f"FINAL: {final_duration:.3f}s")
    print(f"OUTPUT: {output}")


if __name__ == "__main__":
    main()
