#!/usr/bin/env bash
# Actual pure words text code-point rules, synthetic input only.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/words/WordsText.kt
git -C "$root" show "$baseline:$src" | python3 -c 'import re,sys; print(re.sub(r"\bWordsText\b","WordsTextPrevious",sys.stdin.read()),end="")' > "$out/WordsTextPrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -d "$out/classes" "$root/$src" "$out/WordsTextPrevious.kt" "$here/words-codepoints/CodePointReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.words.CodePointReplayKt
