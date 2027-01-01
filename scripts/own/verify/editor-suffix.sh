#!/usr/bin/env bash
# Exact production previousWord/sameText helper bodies; synthetic windows only.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/typing/TypingWord.kt
extract(){ awk '/^        private fun sameText/{p=1} /^        \/\/ `target`/{p=0} /^        fun previousWord\(before: String\)/{p=1} /^        \/\/ The remainder of an elision/{p=0} p{print}' | sed 's/private fun sameText/fun sameText/'; }
{ printf 'package ly.anoma.hex.typing\nimport java.util.Locale\ninternal object TypingWord {\n'; extract < "$root/$src"; printf '}\n'; } > "$out/TypingWord.kt"
{ printf 'package ly.anoma.hex.typing\nimport java.util.Locale\ninternal object TypingWordPrevious {\n'; git -C "$root" show "$baseline:$src" | extract; printf '}\n'; } > "$out/TypingWordPrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -d "$out/classes" "$out/TypingWord.kt" "$out/TypingWordPrevious.kt" "$here/learning-hotpath/EditorSuffixReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.typing.EditorSuffixReplayKt
