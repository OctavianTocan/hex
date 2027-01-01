#!/usr/bin/env bash
# Exact production pure merge function, actual Suggestion/Ranked/lookup declarations.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/typing
{ printf 'package ly.anoma.hex.typing\n'; sed -n '/^internal data class Suggestion(/,/^}/p' "$root/$src/TypingWord.kt"; printf '\ninternal object TypingWord {\n'; sed -n '/^    internal data class Ranked(/p; /^        internal fun lookup(text: String)/p' "$root/$src/TypingWord.kt"; printf '}\n'; } > "$out/TypingTypes.kt"
{ printf 'package ly.anoma.hex.typing\ninternal object JointStrip {\n'; sed -n '/^        fun merge(typed: Suggestion?/,/^        }/p' "$root/$src/JointStrip.kt"; printf '}\n'; } > "$out/JointStrip.kt"
{ printf 'package ly.anoma.hex.typing\ninternal object JointStripPrevious {\n'; git -C "$root" show "$baseline:$src/JointStrip.kt" | sed -n '/^        fun merge(typed: Suggestion?/,/^        }/p'; printf '}\n'; } > "$out/JointStripPrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -d "$out/classes" "$out/TypingTypes.kt" "$out/JointStrip.kt" "$out/JointStripPrevious.kt" "$here/joint-strip/JointStripReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.typing.JointStripReplayKt
