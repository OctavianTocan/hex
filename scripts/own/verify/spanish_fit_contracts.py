#!/usr/bin/env python3
"""Source-bound, finite checks for the English/Spanish physical keyboard fit.

Reads actual row literals and prompt pools. The Python geometry/coverage model
is deliberately not described as an Android execution or a proof of all Kotlin.
"""
from pathlib import Path
import random
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[3]
JAVA = ROOT / "android/app/src/main/java/ly/anoma/hex"
RES = ROOT / "android/app/src/main/res"
fit = (JAVA / "own/fit/ThumbFit.kt").read_text()
profiles = (JAVA / "own/fit/ThumbProfiles.kt").read_text()
evidence = (JAVA / "own/fit/FitEvidence.kt").read_text()
reach = (JAVA / "own/fit/ThumbReach.kt").read_text()
check = (JAVA / "own/fit/FitCheck.kt").read_text()
page = (JAVA / "own/fit/ThumbPage.kt").read_text()
view = (JAVA / "keyboard/KeyPlaneView.kt").read_text()
engine = (JAVA / "keyboard/KeyboardEngine.kt").read_text()
touch = (JAVA / "typing/AdaptiveTouchModel.kt").read_text()
letters_source = (JAVA / "keyboard/KeyboardLetters.kt").read_text()
holds = (JAVA / "keyboard/LetterFeedback.kt").read_text()
plane_rows = (JAVA / "keyboard/PlaneRows.kt").read_text()
exercise_gesture = (JAVA / "keyboard/ExerciseGesture.kt").read_text()

# Bind to production paths, avoid silently passing a test of a different layout.
required = {
    fit: ['KeyboardLetters.rows(code)', 'val rows get() = layout.rows',
          'val line = rows[row]','rows[1].length', 'layout.samples.any',
          'ThumbFit(JSONObject(data.toString()),layout)'],
    profiles: ['"fit:$name" else "fit.${layout.code}:$name"',
               'fitKey(name,fit.layout)', 'load(name,fit.layout)',
               'FitEvidence.key(id(name),fit.layout)', 'resetRefinement(name: String, layout: ThumbLayout)',
               'for (name in names) for (layout in ThumbLayout.entries)'],
    evidence: ['"evidence:$profileId" else "evidence.${layout.code}:$profileId"',
               'old.layout == layout', 'it.layout == layout && it.valid',
               'layout != null && layout != it.layout'],
    reach: ['for (c in fit.layout.samples)', 'fit.layout.center(c)?.second',
            'fit.layout.center(c)?.first'],
    view: ['ThumbLayout.of(page.letterLayout)?.rows == page.lines',
           'profiles.load(layout = keyLayout)',
           'page.letterLayout != check.keyLayout.code',
           '!(activeProfile && current?.letterLayout == "es")',
           'it.fingerprint'],
    engine: ['touchLabelsLayout != layout.layoutCode', 'adaptiveTouchChanged()',
             '!secure && !keyEventEditor && feedback.autocorrect && feedback.spatial',
             'if (explicit) { w.explicit(text); teacher?.untapped() }'],
    holds: ["'a' -> \"aá", "'e' -> \"eé", "'i' -> \"ií", "'o' -> \"oó", "'u' -> \"uúü", "'!' to \"¡", "'?' to \"¿"],
    plane_rows: ['page.letterLayout, digit, letterHolds', 'explicit = true'],
    exercise_gesture: ['ViewConfiguration.getLongPressTimeout()','fit_tap_no_slide'],
    touch: ['append(letters[i]).append(rows[i])', 'key = hash(signature + suffix)',
            'legacySignature?.let { hash(it + suffix) }'],
    check: ['profiles.load(profile,keyLayout)', 'word.all { it in keyLayout.letters }',
            "remaining.firstOrNull { 'ñ' in it }",
            'totals.any { it < 20 }', 'samples[r] >= 20', 'fit_check_minimum',
            'if (drawnHit) s.rawHits += delta', 'if (hit) s.hits += delta',
            's.rawHits += pendingScore.rawHits'],
    page: ['profiles.load(name,fitLayout)', 'val board = if (numeric) symbols else profile.rows',
           'profiles.resetRefinement(name,fitLayout)', 'for (letter in fit.layout.letters.toList().sorted())'],
}
for source, tokens in required.items():
    for token in tokens:
        assert token in source, token
# Accuracy-page reset is tied to the same actual physical layout and never
# clears a different language's trained refinement on unsupported layouts.
accuracy=(JAVA/'own/settings/TypingPages.kt').read_text()
assert 'val layout = ThumbLayout.of(physical.layoutCode)' in accuracy
assert 'profiles.load(name,layout).trained' in accuracy
assert 'layout?.let{profiles.resetRefinement(name,it)}' in accuracy
rows = {
    lang: re.search(r'"'+lang+r'" to listOf\("([^"]+)", "([^"]+)", "([^"]+)"\)', letters_source).groups()
    for lang in ('en', 'es')
}
assert list(map(len,rows['en'])) == [10,9,7]
assert list(map(len,rows['es'])) == [10,10,7] and rows['es'][1][-1] == 'ñ'

def center(lang, c):
    for i, line in enumerate(rows[lang]):
        if c in line:
            step = 7/len(line) if i == 2 else 1
            return (10-len(line)*step)/2+(line.index(c)+.5)*step, i
    raise AssertionError(c)

assert center('en', 'l') == (9.0,1)
assert center('es', 'l') == (8.5,1) and center('es','ñ') == (9.5,1)
assert center('en','a') == (1.0,1) and center('es','a') == (.5,1)
assert center('en','z') == center('es','z') == (2.,2)
# Actual source-bound prefix domains remain disjoint, even with arbitrary
# profile-name suffixes and the same numeric profile ID.
for name in ['', 'Both thumbs', 'A:es', 'fit:es:Ñ', 'fit.es:x', 'evidence.es:4']:
    assert 'fit:'+name != 'fit.es:'+name
    assert not ('fit:'+name).startswith('fit.es:')
for ident in [-1,0,1,2,100,2**63-1]:
    assert f'evidence:{ident}' != f'evidence.es:{ident}'

def region(lang,c):
    if lang == 'en':
        return 0 if c in 'qweasdzx' else 2 if c in 'iopklm' else 1
    x,_ = center(lang,c)
    return 0 if x < 3 else 2 if x >= 7 else 1

assert region('es','ñ') == 2
pool = re.findall(r'"([^"]+)"', re.search(r'private val spanishWords = listOf\((.*?)\n    }',check,re.S)[1])
assert all(c in ''.join(rows['es']) for w in pool for c in w), pool
pool = list(dict.fromkeys(pool))
practice = re.findall(r'"([^"]+)"', re.search(r'private val spanishPractice = listOf\((.*?)\)\n\n@Composable',page,re.S)[1])
assert set(''.join(rows['es'])) <= set(''.join(practice)), practice

# Replay a finite randomized tie-order set of the bounded source algorithm.
# This is prompt-coverage arithmetic, not measured tap accuracy.
coverage = {}
for lang in ('en','es'):
    minimum = [10**9]*3
    lengths = []
    for seed in range(500):
        remaining = [w for w in pool if all(c in ''.join(rows[lang]) for c in w)]
        random.Random(seed).shuffle(remaining)
        totals = [0]*3
        chosen = []
        def take(w):
            chosen.append(w)
            remaining.remove(w)
            for c in w: totals[region(lang,c)] += 1
        if lang == 'es': take(next(w for w in remaining if 'ñ' in w))
        while remaining and len(chosen)<18 and (len(chosen)<6 or min(totals)<20):
            def gain(w):
                counts = [0]*3
                for c in w: counts[region(lang,c)] += 1
                return sum(min(counts[i],max(0,20-totals[i])) for i in range(3))
            take(max(remaining,key=gain))
        assert all(t>=20 for t in totals), (lang,seed,totals)
        assert not any('ñ' in w for w in chosen) if lang=='en' else any('ñ' in w for w in chosen)
        minimum = [min(a,b) for a,b in zip(minimum,totals)]
        lengths.append(len(chosen))
    coverage[lang] = (minimum,min(lengths),max(lengths))

# Resource names, placeholder signatures and the changed direct exercise copy.
def load(dir):
    out={}
    for file in sorted(dir.glob('*.xml')):
        for node in ET.parse(file).getroot():
            if node.tag in ('string','plurals') and node.attrib.get('translatable')!='false':
                k=node.attrib['name']
                assert k not in out, k
                out[k]=node
    return out
a,b=load(RES/'values'),load(RES/'values-es')
assert a.keys()==b.keys()
def fmt(node): return sorted(re.findall(r'%(?:\d+\$)?[a-zA-Z]', ''.join(node.itertext())))
assert {k:fmt(v) for k,v in a.items()} == {k:fmt(v) for k,v in b.items()}
print("Source-bound locale/geometry/storage conditions:", sum(map(len,required.values())))
print("Spanish direct-prompt 500 tie orders per physical layout (min L/M/R, word range):",coverage)
print("Resource inventory",len(a),"matched; NO Android runtime or actual-tap result")
