"""Check the exact ELF pairs packed for fast and baseline ARM64 dictation.

Usage: python3 arm64_ears.py <NDK llvm tools directory> <arm64-v8a with four .so files>
No device, no speculative load; rejects a crossed dependency or accidentally accelerated baseline.
The independent Cortex-A53 smoke check is still necessary to exercise Android runtime code.
"""
from pathlib import Path
import re
import subprocess
import sys

tools, libs = map(Path, sys.argv[1:])
def run(name, *args):
    return subprocess.check_output([tools / name, *args], text=True)

def needs(path):
    d = run("llvm-readelf", "-d", path)
    assert f"Library soname: [{path.name}]" in d, path.name
    return set(re.findall(r"Shared library: \[([^\]]+)\]", d))

engines = {"libears.so", "libearsbase.so"}
for suffix in ("", "base"):
    engine = libs / f"libears{suffix}.so"
    door = libs / f"libhexears{suffix}.so"
    assert needs(door) & engines == {engine.name}, f"{door.name} does not link only {engine.name}"
    assert not needs(engine) & engines, f"{engine.name} depends on another engine"
    asm = run("llvm-objdump", "-d", "--no-show-raw-insn", "--mattr=+dotprod,+fullfp16,+i8mm", engine)
    dot = len(re.findall(r"\b(?:u|s)dot\s+v", asm))
    if not suffix:
        assert dot > 0, "fast variant no longer has the accelerated path"
    else:
        assert not dot, "baseline contains an ARMv8.2 dot-product instruction"
        assert not re.search(r"\b(?:usdot|sudot|smmla|ummla|usmmla|bfmmla|bfdot)\s+v", asm), "baseline contains optional i8mm/BF16 operations"
    print(f"{door.name} -> {engine.name}: {dot} dot-product instructions.")
