#!/usr/bin/env bash
# Actual same BreakIterator word-snap implementation, with sequential traversal, no editor/Android data.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD output directory required}
[[ "$out" != /tmp/* ]]
mkdir -p "$out/scratch"; test ! -e "$out/classes"
base=android/app/src/main/java/ly/anoma/hex/keyboard
extract(){ printf 'package ly.anoma.hex.keyboard\ninternal object DeleteSlide {\n'; awk '/^    companion object \{/{p=1;next} /^    }$/{if(p)exit} p{print}'; printf '}\n'; }
extract < "$root/$base/DeleteSlide.kt" > "$out/DeleteSlide.kt"
git -C "$root" show "$baseline:$base/DeleteSlide.kt" | extract | sed 's/DeleteSlide/DeleteSlidePrevious/g' > "$out/DeleteSlidePrevious.kt"
cp "$root/$base/BoundaryLengths.kt" "$out/BoundaryLengths.kt"
export JAVA_OPTS="-Djava.io.tmpdir=$out/scratch -XX:ActiveProcessorCount=2"
nice -n10 kotlinc -nowarn -language-version 2.1 -jvm-target 17 -d "$out/classes" "$out/"*.kt "$here/editor-interaction/WordSnapReplay.kt"
nice -n10 kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-XX:ActiveProcessorCount=2 -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.keyboard.WordSnapReplayKt
