#!/usr/bin/env bash
# Actual DeleteSlide and CursorSlide boundary helpers, same BreakIterator; no input connection or device.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD output directory required}
[[ "$out" != /tmp/* ]]
mkdir -p "$out/scratch"; test ! -e "$out/classes"
base=android/app/src/main/java/ly/anoma/hex/keyboard
extractDelete(){ printf 'package ly.anoma.hex.keyboard\ninternal object DeleteSlide {\n'; awk '/^    companion object \{/{p=1;next} /^    }$/{if(p)exit} p{print}'; printf '}\n'; }
extractCursor(){ printf 'package ly.anoma.hex.keyboard\nimport java.text.BreakIterator\ninternal object CursorSlide {\n'; awk '/^        fun boundaries\(text: String/{p=1} /^    }$/{if(p)exit} p{print}'; printf '}\n'; }
extractDelete < "$root/$base/DeleteSlide.kt" > "$out/DeleteSlide.kt"
git -C "$root" show "$baseline:$base/DeleteSlide.kt" | extractDelete | sed 's/DeleteSlide/DeleteSlidePrevious/g' > "$out/DeleteSlidePrevious.kt"
extractCursor < "$root/$base/SpaceCursor.kt" > "$out/CursorSlide.kt"
git -C "$root" show "$baseline:$base/SpaceCursor.kt" | extractCursor | sed 's/CursorSlide/CursorSlidePrevious/g' > "$out/CursorSlidePrevious.kt"
cp "$root/$base/BoundaryLengths.kt" "$out/BoundaryLengths.kt"
export JAVA_OPTS="-Djava.io.tmpdir=$out/scratch -XX:ActiveProcessorCount=2"
nice -n10 kotlinc -nowarn -language-version 2.1 -jvm-target 17 -d "$out/classes" "$out/"*.kt "$here/editor-interaction/BoundaryReplay.kt"
nice -n10 kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-XX:ActiveProcessorCount=2 -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.keyboard.BoundaryReplayKt
