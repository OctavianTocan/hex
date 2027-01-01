#!/usr/bin/env bash
# Actual pure words file writer. Generate only the actual own APP_TITLE
# constant for this host replay; no Android runtime or user files.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/speech
words=android/app/src/main/java/ly/anoma/hex/words
rename(){ python3 -c 'import re,sys; print(re.sub(r"\b(WordsWriter|WordsWritten|LearnedFix)\b",lambda m:m.group(0)+"Previous",sys.stdin.read()),end="")'; }
fixes(){ awk '/^internal class DictationFixStore/{exit} !/^import android.content.Context/{print}'; }
git -C "$root" show "$baseline:$words/WordsWriter.kt" | rename > "$out/WordsWriterPrevious.kt"
fixes < "$root/$src/DictationFixes.kt" > "$out/DictationFixes.kt"
python3 - "$root/android/app/build.gradle.kts" > "$out/BuildConfig.kt" <<'PY'
import re,sys,pathlib
name=re.search(r'^val forkName = "([A-Za-z0-9_-]+)"$',pathlib.Path(sys.argv[1]).read_text(),re.M).group(1)
print('package ly.anoma.hex\nobject BuildConfig { const val APP_TITLE = "'+name+'" }')
PY
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -d "$out/classes" "$root/$src/DictationEdits.kt" "$root/$src/VocabularySpelling.kt" "$out/DictationFixes.kt" "$root/$src/WordReplacements.kt" "$root/$words/WordsText.kt" "$root/$words/WordsReader.kt" "$root/$words/StrictJson.kt" "$root/$words/WordsWriter.kt" "$out/WordsWriterPrevious.kt" "$out/BuildConfig.kt" "$here/words-export-order/ExportReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.words.ExportReplayKt
