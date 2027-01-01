#!/usr/bin/env bash
# Actual pure phrase normalization and edit classifier replay, synthetic strings only.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/speech/DictationEdits.kt
rename(){ python3 -c 'import re,sys; print(re.sub(r"\b(DictationWord|DictationText|WordHunk|DictationWordDiff|DictationOutcome|DictationEditPair|DictationEdit|DictationEdits|HeardAlignment)\b",lambda m:m.group(0)+"Previous",sys.stdin.read()),end="")'; }
git -C "$root" show "$baseline:$src" | rename > "$out/DictationEditsPrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -d "$out/classes" "$root/$src" "$out/DictationEditsPrevious.kt" "$here/dictation-phrase-key/PhraseKeyReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.speech.PhraseKeyReplayKt
