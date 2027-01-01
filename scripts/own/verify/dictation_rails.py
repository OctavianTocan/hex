#!/usr/bin/env python3
"""Check that the proof describes the source and verify it with a standard SMT-LIB solver."""
import os
from pathlib import Path
import re
import subprocess

root = Path(__file__).resolve().parents[3]
src = root / "android/app/src/main/java/ly/anoma/hex"
scene = (src / "own/motion/Scene.kt").read_text()
names = re.findall(r"^    (\w+)\(R\.string\.\w+\)[,;]", scene, re.M)
assert (len(names), names.index("Tide"), names.index("Radiance")) == (26, 10, 25)
checks = {
    "own/motion/Scene.kt": ["val fills get() = this == Radiance || this == Tide"],
    "keyboard/DotScopeView.kt": ["from = 0f; to = width.toFloat()", "if (bar == null || scene.fills) return",
      "(across(it, bar, it.width.toFloat()) - left + GAP * stage.dp).coerceIn(0f, to)",
      "minOf(to, across(it, bar, 0f) - left - GAP * stage.dp)", "to = maxOf(from, to)", "const val GAP = 10f",
      "val start = from", "val span = to - from", "stage.wide = span", "canvas.translate(start, 0f)",
      "if (leaving.fills) veil?.across()", "if (!success && radiance)", "val radiance = isRadiance"],
    "keyboard/StripView.kt": ["scope.between(this, if (collapsing) collapseFace else cancelFace, hexFace)", "CompactSpeechText.sceneAlpha(transcriptTail,scope)"],
    "keyboard/CompactSpeechText.kt": ["scope.isRadiance -> .65f", "else -> .4f"],
    "keyboard/VoiceBarView.kt": ["if (scope.isRadiance) .65f else .4f", "scope.between(dockSurface, cancelKey.getChildAt(0), doneKey.getChildAt(0))", "scope.dismiss(dockLight)"],
    "keyboard/VoicePill.kt": ["scope.between("],
    "keyboard/FloatingSurface.kt": ["addView(scope,LayoutParams(-1,-1))", "addView(active, LayoutParams(-1, -1))", "scope.between(this, (cancel as ViewGroup).getChildAt(0), (done as ViewGroup).getChildAt(0))", "CompactSpeechText.sceneAlpha(label.text,scope)", "scope.between(activeSurface, ((if(show)collapse else cancel) as ViewGroup).getChildAt(0), (done as ViewGroup).getChildAt(0))"],
    "own/motion/MotionPage.kt": ["val behind = scene.fills", "if (behind) signal(back.fillMaxSize()", "if (!behind) signal(back.fillMaxSize()"],
}
for file, terms in checks.items():
    text = (src / file).read_text()
    for term in terms:
        assert term in text, (file, term)
checked = subprocess.run([os.environ.get("Z3", "z3"), str(Path(__file__).with_suffix(".smt2"))],
    check=True, text=True, capture_output=True).stdout.split()
assert checked == ["unsat"] * 4 + ["sat"] * 2, checked
print(f"{len(names)} actual scenes; four geometry obligations (unsat) and two reachable witnesses (sat).")
