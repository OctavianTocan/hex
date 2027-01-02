#!/usr/bin/env bash
# Exact previous/current production source using the existing pinned Kotlin compiler
# and actual ordinary compiled app classes. No Android device, user data or network.
# Baseline git revision, fresh SSD output, Java binary, compiler classpath, actual app classpath, actual app Kotlin jar.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
base=${1:?baseline revision}; out=${2:?fresh output}; java=${3:?Java binary}; compiler=${4:?pinned compiler classpath}; cp=${5:?actual app classpath}; friend=${6:?actual compiled app jar}
[[ "$out" == /* && "$out" != /tmp && "$out" != /tmp/* && ! -e "$out" ]]
umask 077; mkdir -m700 "$out" "$out/scratch" "$out/classes"
a=android/app/src/main/java/ly/anoma/hex/speech/VocabularyPacks.kt
b=android/app/src/main/java/ly/anoma/hex/keyboard/PackStripMeasurement.kt
git -C "$root" show "$base:$a" | sed 's/internal object VocabularyPacks {/internal object VocabularyPacksPrevious {/' > "$out/VocabularyPacksPrevious.kt"
git -C "$root" show "$base:$b" | sed 's/PackStripMeasurement/PackStripMeasurementPrevious/g' > "$out/PackStripMeasurementPrevious.kt"
"$java" -Xmx1g -Djava.io.tmpdir="$out/scratch" -cp "$compiler" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib -no-reflect -jvm-target 17 -Xfriend-paths="$friend" -classpath "$cp" -d "$out/classes" \
    "$out/VocabularyPacksPrevious.kt" "$out/PackStripMeasurementPrevious.kt" "$root/$a" "$root/$b" "$here/pack-attribution/AttributionReplay.kt" > "$out/compile.log" 2>&1
"$java" -Xms128m -Xmx1g -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -Djava.io.tmpdir="$out/scratch" -cp "$out/classes:$cp" \
    ly.anoma.hex.keyboard.AttributionReplayKt "$root/android/app/src/main/assets/packs/packs.tsv"
