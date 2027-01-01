#!/usr/bin/env bash
# Actual pure fan geometry and drag logic; synthetic viewports/touch traces only.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
out=${1:?fresh SSD output directory required}; [[ "$out" != /tmp/* ]]
mkdir -p "$out/scratch"; test ! -e "$out/classes"
base="$root/android/app/src/main/java/ly/anoma/hex"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch -XX:ActiveProcessorCount=2" nice -n10 kotlinc -nowarn -language-version 2.1 -jvm-target 17 -d "$out/classes" "$base/keyboard/PillPlacement.kt" "$base/keyboard/FloatingPlacement.kt" "$base/own/anywhere/AnywhereFan.kt" "$here/anywhere-fan/Replay.kt"
nice -n10 kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-XX:ActiveProcessorCount=2 -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.verify.ReplayKt
