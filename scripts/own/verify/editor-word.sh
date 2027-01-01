#!/usr/bin/env bash
# Actual pure word anchor and pick logic: exclude Android InputConnection transaction code.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD output directory required}
[[ "$out" != /tmp/* ]]
mkdir -p "$out/scratch"; test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/keyboard/EditorWord.kt
extract(){ awk '/^import android/{next} /^        fun inspect\(input: InputConnection/{exit} {print}'; printf '    }\n}\n'; }
extract < "$root/$src" > "$out/EditorWord.kt"
git -C "$root" show "$baseline:$src" | extract | sed 's/EditorWord/EditorWordPrevious/g' > "$out/EditorWordPrevious.kt"
{ printf 'package ly.anoma.hex.typing\ninternal object TypingWord {\n'; grep 'const val MAX_LENGTH =' "$root/android/app/src/main/java/ly/anoma/hex/typing/TypingWord.kt"; printf '}\n'; } > "$out/TypingWord.kt"
export JAVA_OPTS="-Djava.io.tmpdir=$out/scratch -XX:ActiveProcessorCount=2"
nice -n10 kotlinc -nowarn -language-version 2.1 -jvm-target 17 -d "$out/classes" "$out/"*.kt "$here/editor-interaction/WordReplay.kt"
nice -n10 kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-XX:ActiveProcessorCount=2 -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.keyboard.WordReplayKt
