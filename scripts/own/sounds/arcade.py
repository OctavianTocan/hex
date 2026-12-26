"""Original short, non-musical game UI effects. Run from the repository root."""
from math import exp, sin, tau, tanh
from pathlib import Path
from random import Random
import struct
import wave

ROOT = Path("android/app/src/main/assets")
RATE = 24000
BANK = ['chip', 'laser', 'switch', 'forge', 'mana', 'bubblejet', 'glitch', 'radar', 'astro', 'rune']
EVENTS = {"start": (95, 1, .9), "stop": (120, -1, .8), "done": (155, .45, 1.15),
          "cancel": (110, -.6, .62), "error": (180, -.25, .48)}
KEYS = {"letter1": (36, .12, 1), "letter2": (34, .18, 1.06), "letter3": (38, .08, .96),
        "delete1": (49, -.48, .8), "enter1": (65, .3, 1.16), "space1": (52, -.1, .65),
        "word1": (57, .68, 1.12), "button1": (42, -.14, 1.28)}


def make(family, name, params):
    ms, slope, pitch = params
    path = ROOT / ("keys/" + family + "-" + name + ".wav" if name in KEYS else "sounds/" + family + "/" + name + ".wav")
    path.parent.mkdir(parents=True, exist_ok=True)
    rand = Random(family + name)
    samples = []
    phase = low = 0
    n = RATE * ms // 1000
    for i in range(n):
        t, u = i / RATE, i / (n - 1)
        f = (800, 1080, 670, 208, 1240, 370, 930, 680, 280, 415)[BANK.index(family)]
        bend = int(u * 5) / 5 if family == "chip" else u
        phase += tau * f * pitch * (1 + slope * (bend - .5)) / RATE
        noise = rand.uniform(-1, 1)
        low += .24 * (noise - low)
        if family == "chip":
            value = tanh(sin(phase) * 4) * .55 + sin(phase * .5) * .28
        elif family == "laser":
            value = sin(phase + 2.7 * exp(-6*u) * sin(phase * 2.1))
        elif family == "switch":
            value = (noise - low) * exp(-16*u) + .4 * sin(phase) + .23 * sin(phase * 3.2)
        elif family == "forge":
            value = .68 * sin(phase) + .27 * sin(phase * 5.37) + .35 * noise * exp(-5*u)
        elif family == "mana":
            value = .6 * sin(phase) + .28 * sin(phase * 1.013) + .32 * sin(phase * 2.65)
        elif family == "bubblejet":
            value = sin(phase * (.66 + .7*u)) * (.5 + .5 * sin(u * 8))
        elif family == "glitch":
            value = (.45 * noise + sin(phase * (1 + int(u*7) % 3))) * (1 if int(u*18) % 4 else .06)
        elif family == "radar":
            value = sin(phase) * (.58 + .42 * sin(u * 14))
        elif family == "astro":
            value = low * 1.7 + .28 * sin(phase)
        else:
            value = .55 * sin(phase) + .32 * sin(phase * 1.81) + .28 * low
        amplitude = min(1, t * 850) * exp(-4.3*u) * (1-u**4)
        if name == "error":
            amplitude *= .58 + .42 * sin(t * 182)
        samples.append(round(12200 * amplitude * tanh(value)))
    with wave.open(str(path), "wb") as stream:
        stream.setparams((1, 2, RATE, n, "NONE", "PCM"))
        stream.writeframes(struct.pack("<%dh" % n, *samples))


if __name__ == "__main__":
    for bank in BANK:
        for event, parameters in (EVENTS | KEYS).items():
            make(bank, event, parameters)
