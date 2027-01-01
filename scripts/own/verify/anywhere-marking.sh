#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "${BASH_SOURCE[0]}")"&&pwd);root=$(cd "$here/../../.."&&pwd)
out=${1:?fresh SSD output}; [[ "$out" != /tmp/* ]]
mkdir -p "$out/scratch";test ! -e "$out/classes"
src="$root/android/app/src/main/java/ly/anoma/hex"
export JAVA_OPTS="-Djava.io.tmpdir=$out/scratch -XX:ActiveProcessorCount=2"
nice -n10 kotlinc -nowarn -language-version 2.1 -jvm-target 17 -d "$out/classes" "$src/keyboard/PillPlacement.kt" "$src/keyboard/FloatingPlacement.kt" "$src/own/anywhere/AnywhereFan.kt" "$src/own/anywhere/AnywhereGesture.kt" "$src/own/anywhere/AnywhereMotion.kt" "$here/anywhere-marking/Replay.kt"
nice -n10 kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-XX:ActiveProcessorCount=2 -classpath "$out/classes" ly.anoma.hex.own.ReplayKt
