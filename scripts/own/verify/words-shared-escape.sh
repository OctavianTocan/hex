#!/usr/bin/env bash
# Actual three shared tab-separated preference codecs, synthetic input only.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/speech
words=android/app/src/main/java/ly/anoma/hex/words
fixes(){ awk '/^internal class DictationFixStore/{exit} !/^import android.content.Context/{print}'; }
undo(){ awk '/^\/\*\* The two lists an import changes/{exit} !/^import android.content.Context/ && !/^import ly.anoma.hex.speech.SpeechPreferences/{print}'; }
renameFix(){ python3 -c 'import re,sys; print(re.sub(r"\b(DictationFix|DictationFixes)\b",lambda m:m.group(0)+"Previous",sys.stdin.read()),end="")'; }
renameRepl(){ python3 -c 'import re,sys; print(re.sub(r"\b(WordReplacements|DictationFix|DictationFixes)\b",lambda m:m.group(0)+"Previous",sys.stdin.read()),end="")'; }
renameUndo(){ python3 -c 'import re,sys; print(re.sub(r"\b(WordsUndo|DictationFixes)\b",lambda m:m.group(0)+"Previous",sys.stdin.read()),end="")'; }
git -C "$root" show "$baseline:$src/DictationFixes.kt" | fixes | renameFix > "$out/DictationFixesPrevious.kt"
git -C "$root" show "$baseline:$src/WordReplacements.kt" | sed '/^internal data class WordReplacement(/d' | renameRepl > "$out/WordReplacementsPrevious.kt"
git -C "$root" show "$baseline:$words/WordsStore.kt" | undo | renameUndo > "$out/WordsUndoPrevious.kt"
fixes < "$root/$src/DictationFixes.kt" > "$out/DictationFixes.kt"
undo < "$root/$words/WordsStore.kt" > "$out/WordsUndo.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -d "$out/classes" "$root/$src/DictationEdits.kt" "$root/$src/VocabularySpelling.kt" "$out/DictationFixes.kt" "$out/DictationFixesPrevious.kt" "$root/$src/WordReplacements.kt" "$out/WordReplacementsPrevious.kt" "$root/$words/WordsText.kt" "$root/$words/WordsReader.kt" "$root/$words/StrictJson.kt" "$root/$words/WordsMerge.kt" "$out/WordsUndo.kt" "$out/WordsUndoPrevious.kt" "$here/words-shared-escape/SharedReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.words.SharedReplayKt
