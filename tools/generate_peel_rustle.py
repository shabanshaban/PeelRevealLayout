"""Generate the original synthetic film-peeling loop; no recordings or third-party assets.

Only Python's standard library is needed. Runtime Android code plays the prebuilt WAV.
Run from any directory: python tools/generate_peel_rustle.py
"""
from pathlib import Path
import math
import random
import struct
import wave

RATE = 32000
COUNT = RATE
OVERLAP = 512
rng = random.Random(924671)
signal = []
low = high = flutter = 0.0
clicks = []
for i in range(COUNT + OVERLAP):
    noise = rng.uniform(-1.0, 1.0)
    low += 0.07 * (noise - low)
    high += 0.72 * (noise - high)
    flutter += 0.0007 * (rng.uniform(-1.0, 1.0) - flutter)
    grain = (high - low) * (0.12 + 0.045 * math.sin(i / RATE * 2 * math.pi * 37))
    # Short, irregular stick-slip crackles mixed into a quieter friction bed.
    if rng.random() < 0.0016:
        clicks.append([0, rng.uniform(0.08, 0.25), rng.uniform(1700, 6200), rng.uniform(40, 150)])
    crackle = 0.0
    alive = []
    for age, amplitude, frequency, decay in clicks:
        crackle += amplitude * math.exp(-age / decay) * math.sin(age / RATE * 2 * math.pi * frequency)
        if age < decay * 6:
            alive.append([age + 1, amplitude, frequency, decay])
    clicks = alive
    signal.append((grain + crackle) * (0.82 + 0.18 * math.sin(i / RATE * 2 * math.pi * 2.3)) + flutter * 0.08)

# Crossfade the extra tail into the head so looping does not add a periodic click.
for i in range(OVERLAP):
    t = i / OVERLAP
    blend = t * t * (3 - 2 * t)
    signal[i] = signal[COUNT + i] * (1 - blend) + signal[i] * blend
signal = signal[:COUNT]
mean = sum(signal) / COUNT
signal = [x - mean for x in signal]
rms = math.sqrt(sum(x * x for x in signal) / COUNT)
gain = min(0.095 / rms, 0.75 / max(abs(x) for x in signal))
samples = [round(x * gain * 32767) for x in signal]
destination = Path(__file__).resolve().parents[1] / 'peelreveal/src/main/res/raw/peel_rustle.wav'
destination.parent.mkdir(parents=True, exist_ok=True)
with wave.open(str(destination), 'wb') as output:
    output.setnchannels(1)
    output.setsampwidth(2)
    output.setframerate(RATE)
    output.writeframes(struct.pack('<' + 'h' * COUNT, *samples))
print(f'Generated {destination.name}: mono PCM16, {RATE} Hz, 1 second, {destination.stat().st_size} bytes')
