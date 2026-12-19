"""Build deterministic 16 kHz PCM variations from actual local Turkish TTS WAVs.
This is a synthetic speech smoke test, not a field accuracy benchmark."""
from pathlib import Path
import array
import math
import random
import sys
import wave

def read(path):
    with wave.open(path, "rb") as f:
        assert f.getsampwidth() == 2
        rate = f.getframerate()
        channels = f.getnchannels()
        a = array.array("h", f.readframes(f.getnframes()))
    if sys.byteorder != "little":
        a.byteswap()
    if channels > 1:
        a = [sum(a[i:i+channels]) / channels for i in range(0, len(a), channels)]
    return a, rate

def make(path, out, speed=1, gain=1, noise=0, seed=0):
    a, rate = read(path)
    r = random.Random(seed)
    step = rate * speed / 16000
    data = array.array("h", [0] * 3200)
    for index in range(int((len(a)-1) / step)):
        pos = index * step
        lo = int(pos)
        frac = pos - lo
        v = (a[lo] * (1-frac) + a[lo+1] * frac) * gain + r.gauss(0, noise)
        data.append(max(-32760, min(32760, round(v))))
    data.extend([0] * 3200)
    if sys.byteorder != "little":
        data.byteswap()
    Path(out).write_bytes(data.tobytes())

folder = Path(sys.argv[1])
positive = folder / "wake-positive.wav"
make(positive, folder / "wake-1.pcm")
make(positive, folder / "wake-2.pcm", .96, .78, 20, 1)
make(positive, folder / "wake-3.pcm", 1.04, .88, 30, 2)
make(positive, folder / "wake-4.pcm", 1.02, .83, 40, 3)
make(folder / "mehir-test.wav", folder / "wake-negative.pcm")
make(folder / "wake-near.wav", folder / "wake-near.pcm")
