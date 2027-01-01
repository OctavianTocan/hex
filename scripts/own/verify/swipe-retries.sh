#!/usr/bin/env bash
# Actual pure SwipeText/SwipeRetries and shared anchor helpers; no editor connection.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD output directory required}
[[ "$out" != /tmp/* ]]
mkdir -p "$out/scratch"; test ! -e "$out/classes"
base=android/app/src/main/java/ly/anoma/hex/keyboard
extract(){ awk '/^import /{next} /^\/\*\* The light trail/{exit} {print}'; }
extract < "$root/$base/SwipeTyping.kt" > "$out/SwipeTyping.kt"
git -C "$root" show "$baseline:$base/SwipeTyping.kt" | extract | sed -e 's/SwipeText/SwipeTextPrevious/g' -e 's/SwipeRetries/SwipeRetriesPrevious/g' > "$out/SwipeTypingPrevious.kt"
cp "$root/$base/EditorAnchors.kt" "$root/$base/SpaceRules.kt" "$out/"
export JAVA_OPTS="-Djava.io.tmpdir=$out/scratch -XX:ActiveProcessorCount=2"
nice -n10 kotlinc -nowarn -language-version 2.1 -jvm-target 17 -d "$out/classes" "$out/"*.kt "$here/editor-interaction/SwipeReplay.kt"
nice -n10 kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-XX:ActiveProcessorCount=2 -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.keyboard.SwipeReplayKt
