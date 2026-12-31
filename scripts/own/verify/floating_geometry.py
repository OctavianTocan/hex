"""Source-bound geometry obligations, plus reachability of a counterexample without clamping."""
import os
from pathlib import Path
import subprocess
here = Path(__file__).resolve()
source = here.parents[3] / "android/app/src/main/java/ly/anoma/hex/keyboard"
facts = {
    "PillPlacement.kt": ["min.coerceAtMost(a.w), a.w", "a.w-w", "a.h-h", "w,h", "n/travel).coerceIn(0f,1f)"],
    "MovingPill.kt": ["bottom-top<height", "placement?.fit(a,height,min)", "popup.update(b.x,b.y,b.w,height)",
                      "body.cancelChildren()", "body.width-dp(54)",
                      "popup.showAtLocation(host", "isTouchModal = false", "ignoreUntilUp=true"],
    "HexKeyboard.kt": ["bar?.undocked == true", "Insets.TOUCHABLE_INSETS_REGION", "outInsets.touchableRegion.setEmpty()"],
    "VoiceSubtype.kt": ["lab && collapsed && !secure"],
}
for name,rows in facts.items():
    text = (source / name).read_text()
    for row in rows:
        assert row in text, (name,row)
result = subprocess.run([os.environ.get("Z3","z3"), str(here.with_suffix(".smt2"))],capture_output=True,check=True,text=True)
assert result.stdout.split() == ["unsat","unsat","unsat","sat"],result.stdout
print("Three universal integer-pixel obligations and one unbounded-drag counterexample; four source bindings.")
