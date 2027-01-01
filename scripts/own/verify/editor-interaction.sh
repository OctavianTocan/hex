#!/usr/bin/env bash
# Actual pure editor anchors and punctuation helpers, deterministic synthetic windows only.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD output directory required}
[[ "$out" != /tmp/* ]]
mkdir -p "$out/scratch"; test ! -e "$out/classes"
for name in EditorAnchors SpaceRules; do
 src=android/app/src/main/java/ly/anoma/hex/keyboard/$name.kt
 cp "$root/$src" "$out/$name.kt"
 git -C "$root" show "$baseline:$src" | sed -e 's/EditorAnchors/EditorAnchorsPrevious/g' -e 's/SpaceRules/SpaceRulesPrevious/g' > "$out/${name}Previous.kt"
done
export JAVA_OPTS="-Djava.io.tmpdir=$out/scratch -XX:ActiveProcessorCount=2"
nice -n10 kotlinc -nowarn -language-version 2.1 -jvm-target 17 -d "$out/classes" "$out/"*.kt "$here/editor-interaction/Replay.kt"
nice -n10 kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-XX:ActiveProcessorCount=2 -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.keyboard.ReplayKt
