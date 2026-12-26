"""Makes Intent's sounds, the same files on the phone and the web.

start.wav plays when a pomodoro begins (by hand, or when a break ends);
end.wav when a pomodoro finishes. Each is one dry marimba note: a round
fundamental with a woody overtone at four times the pitch that dies almost
at once, a 4 ms attack so it doesn't click, and a quick fade of about half
a second, with no ringing tail. The start is a fifth higher (D5) than the
end (G4), so the two are never mistaken.

Run it with plain Python 3 (no packages):

    python3 sounds/make.py
"""

import math
import struct
import wave
from pathlib import Path

RATE = 24000
LENGTH = 0.6  # seconds
# (ratio to the note, loudness, how fast it fades)
PARTIALS = [(1.0, 1.0, 9.0), (4.0, 0.16, 18.0), (9.9, 0.025, 45.0)]


def marimba(note, length):
    """One dry marimba note, as samples."""
    out = []
    for i in range(int(length * RATE)):
        t = i / RATE
        attack = min(1.0, t / 0.004)
        tail = min(1.0, (length - t) / 0.25)
        out.append(attack * tail * sum(a * math.exp(-d * t) * math.sin(2 * math.pi * note * r * t) for r, a, d in PARTIALS))
    return out


def make(name, note):
    write(name, marimba(note, LENGTH))


def write(name, out):
    scale = 0.45 / max(abs(x) for x in out)
    frames = b"".join(struct.pack("<h", int(x * scale * 32767)) for x in out)
    root = Path(__file__).resolve().parent.parent
    for dest in (root / "app/src/main/res/raw", root / "web/public/sounds"):
        with wave.open(str(dest / f"{name}.wav"), "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(RATE)
            w.writeframes(frames)


make("start", 587.3)  # D5
make("end", 392.0)  # G4
