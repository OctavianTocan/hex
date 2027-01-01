#!/usr/bin/env bash
# Actual pure Undo codec; no Android preferences or real user records.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/speech
words=android/app/src/main/java/ly/anoma/hex/words
rename(){ python3 -c 'import re,sys; print(re.sub(r"\bWordsUndo\b","WordsUndoPrevious",sys.stdin.read()),end="")'; }
undo(){ awk '/^\/\*\* The two lists an import changes/{exit} !/^import android.content.Context/ && !/^import ly.anoma.hex.speech.SpeechPreferences/{print}'; }
fixes(){ awk '/^internal class DictationFixStore/{exit} !/^import android.content.Context/{print}'; }
git -C "$root" show "$baseline:$words/WordsStore.kt" | undo | rename > "$out/WordsUndoPrevious.kt"
undo < "$root/$words/WordsStore.kt" > "$out/WordsUndo.kt"
fixes < "$root/$src/DictationFixes.kt" > "$out/DictationFixes.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -d "$out/classes" "$root/$src/DictationEdits.kt" "$root/$src/VocabularySpelling.kt" "$out/DictationFixes.kt" "$root/$src/WordReplacements.kt" "$root/$words/WordsText.kt" "$root/$words/WordsReader.kt" "$root/$words/StrictJson.kt" "$root/$words/WordsMerge.kt" "$out/WordsUndo.kt" "$out/WordsUndoPrevious.kt" "$here/words-import-undo/UndoReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.words.UndoReplayKt
