#!/usr/bin/env bash
# Actual pure custom vocabulary replacement rules and words-file validators.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/speech
words=android/app/src/main/java/ly/anoma/hex/words
rename(){ python3 -c 'import re,sys; print(re.sub(r"\b(WordReplacement|WordReplacements)\b",lambda m:m.group(0)+"Previous",sys.stdin.read()),end="")'; }
fixes(){ awk '/^internal class DictationFixStore/{exit} !/^import android.content.Context/{print}'; }
git -C "$root" show "$baseline:$src/WordReplacements.kt" | rename > "$out/WordReplacementsPrevious.kt"
fixes < "$root/$src/DictationFixes.kt" > "$out/DictationFixes.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -d "$out/classes" "$root/$src/DictationEdits.kt" "$root/$src/VocabularySpelling.kt" "$out/DictationFixes.kt" "$root/$src/WordReplacements.kt" "$out/WordReplacementsPrevious.kt" "$root/$words/WordsText.kt" "$root/$words/WordsReader.kt" "$root/$words/StrictJson.kt" "$here/custom-replacement-validation/ValidationReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.speech.ValidationReplayKt
