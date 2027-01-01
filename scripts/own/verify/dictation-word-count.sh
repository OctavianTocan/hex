#!/usr/bin/env bash
# Actual pure dictation scanner/classifier + fix functions. Synthetic inputs only, no preference access.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/speech
rename(){ python3 -c 'import re,sys; print(re.sub(r"\b(DictationWord|DictationText|WordHunk|DictationWordDiff|DictationOutcome|DictationEditPair|DictationEdit|DictationEdits|HeardAlignment|DictationFix|DictationFixes)\b",lambda m:m.group(0)+"Previous",sys.stdin.read()),end="")'; }
fixes(){ awk '/^internal class DictationFixStore/{exit} !/^import android.content.Context/{print}'; }
git -C "$root" show "$baseline:$src/DictationEdits.kt" | rename > "$out/DictationEditsPrevious.kt"
git -C "$root" show "$baseline:$src/DictationFixes.kt" | fixes | rename > "$out/DictationFixesPrevious.kt"
fixes < "$root/$src/DictationFixes.kt" > "$out/DictationFixes.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -d "$out/classes" "$root/$src/DictationEdits.kt" "$root/$src/VocabularySpelling.kt" "$out/DictationEditsPrevious.kt" "$out/DictationFixes.kt" "$out/DictationFixesPrevious.kt" "$here/dictation-word-count/WordCountReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.speech.WordCountReplayKt
