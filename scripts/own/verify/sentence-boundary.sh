#!/usr/bin/env bash
# Both exact production helper bodies extracted from TypingWord, no IME or user context.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/typing/TypingWord.kt
{ printf 'package ly.anoma.hex.typing\ninternal object TypingWord {\n'; sed -n '/^        fun startsSentence(before: String): Boolean {/,/^        }/p' "$root/$src"; printf '}\n'; } > "$out/TypingWord.kt"
{ printf 'package ly.anoma.hex.typing\ninternal object TypingWordPrevious {\n'; git -C "$root" show "$baseline:$src" | sed -n '/^        fun startsSentence(before: String): Boolean {/,/^        }/p'; printf '}\n'; } > "$out/TypingWordPrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -d "$out/classes" "$out/TypingWord.kt" "$out/TypingWordPrevious.kt" "$here/learning-hotpath/SentenceBoundaryReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.typing.SentenceBoundaryReplayKt
