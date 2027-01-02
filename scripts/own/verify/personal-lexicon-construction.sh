#!/usr/bin/env bash
# Exact previous/current source plus existing compiled app support and real
# immutable shipped models, no Android provider or package manager.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
base=${1:?baseline revision}; out=${2:?fresh SSD output}; java=${3:?Java binary}; compiler=${4:?pinned compiler classpath}; cp=${5:?actual app classpath}; friend=${6:?actual Kotlin app jar}
[[ "$out" == /* && "$out" != /tmp && "$out" != /tmp/* && ! -e "$out" ]]
umask 077; mkdir -m700 "$out" "$out/scratch" "$out/classes"
a=android/app/src/main/java/ly/anoma/hex/typing/PersonalWords.kt
git -C "$root" show "$base:$a" | sed -e 's/PersonalWords/PersonalWordsPrevious/g' -e 's/\bLexicon\b/LexiconPrevious/g' > "$out/PersonalWordsPrevious.kt"
"$java" -Xmx1g -Djava.io.tmpdir="$out/scratch" -cp "$compiler" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib -no-reflect -jvm-target 17 -Xfriend-paths="$friend" -classpath "$cp" -d "$out/classes" \
    "$out/PersonalWordsPrevious.kt" "$root/$a" "$here/personal-lexicon-construction/Replay.kt" > "$out/compile.log" 2>&1
"$java" -Xms128m -Xmx1g -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -Djava.io.tmpdir="$out/scratch" -cp "$out/classes:$cp" \
    ly.anoma.hex.typing.ReplayKt "$root/android/app/src/main/assets"
