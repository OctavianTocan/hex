#!/usr/bin/env bash
# Extract the exact standalone Slip enum, leaving unused history/Android
# dependencies out of this local synthetic component replay.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd);root=$(cd "$here/../../.." && pwd)
baseline=${1:?exact baseline commit required};out=${2:?fresh SSD output required}
mkdir -p "$out/scratch";out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/keyboard/CorrectionTrace.kt
{ echo 'package ly.anoma.hex.keyboard';git -C "$root" show "$baseline:$src" | sed -n '/^internal enum class Slip /,$p' | sed 's/Slip/SlipPrevious/g'; } > "$out/SlipPrevious.kt"
{ echo 'package ly.anoma.hex.keyboard';sed -n '/^internal enum class Slip /,$p' "$root/$src"; } > "$out/Slip.kt"
grep -q 'internal enum class SlipPrevious' "$out/SlipPrevious.kt"
grep -q 'internal enum class Slip ' "$out/Slip.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -d "$out/classes" "$out/SlipPrevious.kt" "$out/Slip.kt" "$here/slip/SlipReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.keyboard.SlipReplayKt
