"""Makes the keyboard's own key sounds (android/app/src/main/assets/keys) from recipes.json, which are Cuelume's `type`,
`tap` and `select` cues (MIT, Daniel Belyi) with a drier `tap` for the first family. Everything is synthesised: sines and filtered
noise that swell in along a line and die away. Run from the repository's root: python3 scripts/own/sounds/make.py"""
import json, math, random, struct, wave
from pathlib import Path

RATE = 48000
NAMES = {"default": "soft", "mech": "click", "bubble": "bubble", "press": "press"}
# What each kind of key makes of its cue: the cue, its emphasis (0 to 2), pitch, level, length, and how many takes.
KINDS = {
    "letter": ("type", 1, 1.0, 1.0, 1.0, 3),
    "space": ("type", 1, 0.86, 1.08, 1.15, 1),
    "delete": ("type", 1, 0.92, 0.9, 1.0, 1),
    "enter": ("type", 2, 0.8, 1.12, 1.25, 1),
    "word": ("select", 1, 1.0, 1.0, 1.0, 1),
    "button": ("tap", 1, 0.97, 0.92, 1.0, 1),
}
LEVELS = {"normal": 1, "strong": 2}


def band(samples, tune, q):
    out, z1, z2, b0, a1, a2 = [], 0.0, 0.0, 0.0, 0.0, 0.0
    for i, x in enumerate(samples):
        if i % 8 == 0:
            w = 2 * math.pi * min(tune(i / RATE), RATE / 2 - 1) / RATE
            alpha = math.sin(w) / (2 * q)
            a0 = 1 + alpha
            b0, a1, a2 = alpha / a0, -2 * math.cos(w) / a0, (1 - alpha) / a0
        y = b0 * x + z1
        z1 = -a1 * y + z2
        z2 = -b0 * x - a2 * y
        out.append(y)
    return out


def low(samples, tune, q):
    out, z1, z2, b0, b1, a1, a2 = [], 0.0, 0.0, 0.0, 0.0, 0.0, 0.0
    for i, x in enumerate(samples):
        if i % 8 == 0:
            w = 2 * math.pi * min(tune(i / RATE), RATE / 2 - 1) / RATE
            alpha = math.sin(w) / (2 * 10 ** (q / 20))
            a0 = 1 + alpha
            b1 = (1 - math.cos(w)) / a0
            b0, a1, a2 = b1 / 2, -2 * math.cos(w) / a0, (1 - alpha) / a0
        y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b0 * x - a2 * y
        out.append(y)
    return out


def render(recipe, emphasis, pitch, level, length, dice):
    layers = [l for l in recipe["layers"] if LEVELS.get(l.get("from"), 0) <= emphasis]
    total = []
    for l in layers:
        attack, decay = l["attack"], l["decay"] * length
        tone = l["kind"] == "tone"
        start = l["frequency" if tone else "filterFrequency"] * pitch
        to, time = l.get("glideTo"), l.get("glideTime") or attack + decay
        at = lambda t: start * (to * pitch / start) ** (min(t, time) / time) if to else start
        count = int((attack + decay * 1.2) * RATE)
        if tone:
            phase, raw = 0.0, []
            for i in range(count):
                raw.append(math.sin(2 * math.pi * phase))
                phase += at(i / RATE) / RATE
        else:
            noise = [dice.uniform(-1, 1) for _ in range(count)]
            raw = (low if l.get("filterType") == "lowpass" else band)(noise, at, l.get("filterQ", 1.0))
        tau = decay / (3 * math.log(10))
        offset = int(l.get("offset", 0) * RATE)
        total += [0.0] * (offset + count - len(total))
        for i, x in enumerate(raw):
            t = i / RATE
            total[offset + i] += x * l["peak"] * level * (t / attack if t < attack else math.exp(-(t - attack) / tau))
    return [x * recipe["masterGain"] for x in total]


def main():
    recipes = json.loads(Path(__file__).with_name("recipes.json").read_text())
    folder = Path("android/app/src/main/assets/keys")
    for family, name in NAMES.items():
        dice = random.Random(7)
        made = {}
        for kind, (cue, emphasis, pitch, level, length, takes) in KINDS.items():
            for take in range(takes):
                bend = 1 + (take - 1) * 0.03 if takes > 1 else 1
                made[f"{kind}{take + 1}"] = render(recipes[family][cue], emphasis, pitch * bend, level, length, dice)
        # The letters of every family are equally loud, and nothing in it is more than a little louder than them.
        def power(s): return math.sqrt(sum(x * x for x in s[:RATE // 50]) / (RATE // 50))
        letter = sum(power(made[f"letter{i}"]) for i in (1, 2, 3)) / 3
        for key, samples in made.items():
            mine = power(samples)
            wanted = 0.05 * min(1.25, max(0.7, mine / letter))
            gain = min(wanted / mine, 0.9 / max(map(abs, samples)))
            # A tail that ends in silence, not in a step.
            samples = samples[:RATE // 11]
            fade = min(len(samples), RATE // 100 if len(samples) > RATE // 12 else RATE // 500)
            out = [x * gain * min(1, (len(samples) - 1 - i) / fade) for i, x in enumerate(samples)]
            with wave.open(str(folder / f"{name}-{key}.wav"), "wb") as f:
                f.setnchannels(1); f.setsampwidth(2); f.setframerate(RATE)
                f.writeframes(b"".join(struct.pack("<h", round(x * 32767)) for x in out))
            print(name, key, f"{len(out) / 48:.0f} ms", f"peak {max(map(abs, out)):.2f}")


if __name__ == "__main__":
    main()
