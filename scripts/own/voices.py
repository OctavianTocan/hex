#!/usr/bin/env python3
"""Writes assets/models/voices.txt, the voices Read aloud can download, with each file's size and SHA-256 as Hugging Face has them.

Usage: python3 -I scripts/own/voices.py
A model's line: id, name, audio.cpp's family, what the model calls its language, languages, bytes, SHA-256, address, and the last three
again for one that comes in two files.
Its speakers follow, each starting with ">": id, name, the one language it is for or "*", and for a voice in a file of its own bytes, SHA-256, address."""
import json, pathlib, urllib.request

REPO, REVISION = 'audio-cpp/audio.cpp-gguf', '0dc9c9307387635eb7731ae879671026c6994824'
LFM3 = 'LiquidAI/LFM3-Audio-2B-GGUF', 'fcfae9027c00a6f3f872c48a841cfeb77e2b5a1c'
OUT = pathlib.Path(__file__).resolve().parents[2] / 'android/app/src/main/assets/models/voices.txt'
PHONON, POCKET, SMALL = 'Gradium-Phonon-GGUF', 'PocketTTS-GGUF', 'PocketTTS-Small-GGUF'

def own(*names): return [(n, n.capitalize(), '*', None) for n in names]
def phonon(code, name, languages):
    at = f'{PHONON}/40m-{code}'
    return (f'phonon-{code}', name, 'gradium_phonon', '', languages, f'{at}/phonon-40m-{code}-q8_0.gguf', [('default', 'Phonon', '*', f'{at}/default-voice.safetensors')])
def pocket(code, tongue, *names):
    at = f'{POCKET}/{tongue}'
    return (f'pocket-{code}', 'PocketTTS', 'pocket_tts', tongue, code, f'{at}/pocket-tts-{tongue}-q8_0.gguf',
            [(n, n.replace('_', ' ').title(), '*', f'{at}/embeddings/{n}.safetensors') for n in names])
def small(size):
    at = f'{SMALL}/english-{size}'
    return (f'pocket-small-{size}', f'PocketTTS Small {size.upper()}', 'pocket_tts_small', '', 'en', f'{at}/english-{size}-f32.gguf', [('alba', 'Alba', '*', f'{at}/embeddings/alba.safetensors')])

# What LFM3 calls its languages, but for English, of which it has two kinds.
LFM3_SPEAKS = {'ar': 'arabic', 'da': 'danish', 'de': 'german', 'el': 'greek', 'en': 'american_english', 'es': 'spanish', 'fi': 'finnish', 'fr': 'french',
               'he': 'hebrew', 'it': 'italian', 'ja': 'japanese', 'ko': 'korean', 'nl': 'dutch', 'pl': 'polish', 'pt': 'portuguese', 'sv': 'swedish',
               'tr': 'turkish', 'zh': 'chinese'}

# A file is a path in audio.cpp's own repository, or that of another repository, a revision there and a path.
MODELS = [
    phonon('en', 'Phonon English', 'en'), phonon('es', 'Phonon Spanish', 'es'),
    phonon('de', 'Phonon German', 'de'), phonon('fr', 'Phonon French', 'fr'), phonon('it', 'Phonon Italian', 'it'), phonon('pt', 'Phonon Portuguese', 'pt'),
    phonon('multilingual', 'Phonon, five languages', 'en es de fr pt'),
    pocket('en', 'english', 'alba', 'anna', 'charles', 'eve', 'george', 'jane', 'mary', 'michael', 'paul', 'vera'),
    pocket('es', 'spanish', 'lola', 'alba', 'anna', 'charles', 'eve', 'george', 'jane', 'michael', 'paul', 'rafael'),
    pocket('de', 'german', 'juergen', 'alba', 'anna', 'michael'), pocket('fr', 'french', 'estelle', 'alba', 'cosette', 'marius'),
    pocket('it', 'italian', 'giovanni', 'alba', 'anna', 'michael'), pocket('pt', 'portuguese', 'rafael', 'alba', 'anna', 'michael'),
    small('2m'), small('7m'), small('18m'),
    ('supertonic', 'Supertonic 3', 'supertonic', '', 'en es ro de fr it pt', 'Supertonic-3-GGUF/supertonic-3-q8_0.gguf',
     [(f'{k}{i}', f'{"Woman" if k == "F" else "Man"} {i}', '*', None) for k in 'FM' for i in range(1, 6)]),
    ('neutts-mini', 'NeuTTS Mini', 'neutts_mini', '', 'en es de fr it pt', 'NeuTTS-Mini-1-GGUF/neutts-mini-1-q8_0.gguf',
     [(n, n.capitalize(), l, None) for l, names in {'en': 'amelia oscar', 'es': 'lucia carmen diego', 'de': 'jonas lena felix', 'fr': 'camille chloe louis',
                                                    'it': 'giulia marco', 'pt': 'rafael beatriz'}.items() for n in names.split()]),
    # The first letter of a Kokoro speaker says the language: a is American, b is British.
    ('kokoro', 'Kokoro', 'kokoro_tts', '', 'en es fr it pt', 'Kokoro-82M-GGUF/kokoro-82m-q8_0.gguf',
     [(n, n[3:].capitalize() + (', British' if n[0] == 'b' else ''), {'a': 'en', 'b': 'en', 'e': 'es', 'f': 'fr', 'i': 'it', 'p': 'pt'}[n[0]], None) for n in
      ('af_heart af_bella af_nicole af_alloy af_aoede af_jessica af_kore af_nova af_river af_sarah af_sky am_michael am_fenrir am_puck am_adam '
       'am_echo am_eric am_liam am_onyx am_santa bf_emma bf_alice bf_isabella bf_lily bm_george bm_daniel bm_fable bm_lewis '
       'ef_dora em_alex em_santa ff_siwis if_sara im_nicola pf_dora pm_alex pm_santa').split()]),
    ('lfm3', 'LFM3-Audio', 'lfm3_audio', '', ' '.join(LFM3_SPEAKS), (*LFM3, 'LFM3-Audio-2B-Q4_0.gguf'),
     [(f'{t}_{k}', {'female': 'Woman', 'male': 'Man'}[k] + also, l, None) for l, t, also in
      [('en', 'american_english', ', American'), ('en', 'british_english', ', British')] + [(l, t, '') for l, t in LFM3_SPEAKS.items() if l != 'en']
      for k in ('female', 'male')], (*LFM3, 'mmproj-LFM3-Audio-2B-Q8_0.gguf')),
]

def at(file): return file if isinstance(file, tuple) else (REPO, REVISION, file)
wanted = {}
for m in MODELS:
    for repo, revision, path in map(at, [m[5], *m[7:]] + [s[3] for s in m[6] if s[3]]): wanted.setdefault((repo, revision), []).append(path)
facts = {}
for (repo, revision), paths in wanted.items():
    for i in range(0, len(paths), 80):
        ask = urllib.request.Request(f'https://huggingface.co/api/models/{repo}/paths-info/{revision}', json.dumps({'paths': paths[i:i + 80]}).encode(), {'Content-Type': 'application/json'})
        for f in json.load(urllib.request.urlopen(ask, timeout=60)): facts[repo, f['path']] = (str(f['size']), f['lfs']['oid'])
def file(of):
    repo, revision, path = at(of)
    return [*facts[repo, path], f'{repo}/resolve/{revision}/{path}']
lines = []
for id, name, family, tongue, languages, path, speakers, *second in MODELS:
    lines.append('\t'.join([id, name, family, tongue, languages, *file(path), *(x for s in second for x in file(s))]))
    lines += ['\t'.join(['>', *s[:3], *(file(s[3]) if s[3] else [])]) for s in speakers]
OUT.write_text('\n'.join(lines) + '\n')
print(len(MODELS), 'voices with', sum(len(m[6]) for m in MODELS), 'speakers')
