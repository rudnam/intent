"""Makes Intent's sounds, the same files on the phone and the web.

start.wav plays when a pomodoro begins (by hand, or when a break ends);
end.wav when a pomodoro finishes. Each is one dry marimba note: a round
fundamental with a woody overtone at four times the pitch that dies almost
at once, a 4 ms attack so it doesn't click, and a quick fade of about half
a second, with no ringing tail. The start is a fifth higher (D5) than the
end (G4), so the two are never mistaken.

alarm_*.wav are the alarm's own sounds, one loop each (the phone repeats it
and raises the volume from quiet over 30 seconds):

- marimba: the same dry marimba rising G4, B4, D5, then a rest.
- bell: one soft bell, a round tone with a quiet inharmonic overtone, struck
  every two seconds and left to fade.
- pulse: two short, rounded beeps and a rest, the plainest wake-up call.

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


def at(length, *notes):
    """A loop of the given length with each (start, samples) mixed in."""
    out = [0.0] * int(length * RATE)
    for start, samples in notes:
        for i, x in enumerate(samples):
            j = int(start * RATE) + i
            if j < len(out):
                out[j] += x
    return out


def bell(note, length):
    out = []
    for i in range(int(length * RATE)):
        t = i / RATE
        attack = min(1.0, t / 0.006)
        tail = min(1.0, (length - t) / 0.3)
        out.append(attack * tail * (math.exp(-2.2 * t) * math.sin(2 * math.pi * note * t)
                                    + 0.18 * math.exp(-4.5 * t) * math.sin(2 * math.pi * note * 2.76 * t)
                                    + 0.05 * math.exp(-9.0 * t) * math.sin(2 * math.pi * note * 5.4 * t)))
    return out


def beep(note, length):
    out = []
    for i in range(int(length * RATE)):
        t = i / RATE
        edge = min(1.0, t / 0.012, (length - t) / 0.012)
        out.append(edge * (math.sin(2 * math.pi * note * t) + 0.12 * math.sin(2 * math.pi * note * 2 * t)))
    return out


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
write("alarm_marimba", at(2.4, (0.0, marimba(392.0, LENGTH)), (0.3, marimba(493.9, LENGTH)), (0.6, marimba(587.3, LENGTH))))
write("alarm_bell", at(2.0, (0.0, bell(659.3, 2.0))))  # E5
write("alarm_pulse", at(1.6, (0.0, beep(880.0, 0.14)), (0.26, beep(880.0, 0.14))))  # A5
