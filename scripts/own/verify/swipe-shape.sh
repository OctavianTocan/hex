#!/usr/bin/env bash
# Real immutable model and actual shape-only decoder, with deterministic public/synthetic swipes.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/typing; android=${ANDROID_HOME:?ANDROID_HOME required}/platforms/android-36/android.jar
# Compile the complete actual SwipeDecoder class; exclude the separate Android SwipeReader wrapper.
awk '/^\/\*\* What a swipe reads as for one language/{exit}{print}' "$root/$src/SwipeDecoder.kt" > "$out/SwipeDecoder.kt"
git -C "$root" show "$baseline:$src/SwipeDecoder.kt" | awk '/^\/\*\* What a swipe reads as for one language/{exit}{print}' | sed 's/SwipeDecoder/SwipeDecoderPrevious/g' > "$out/SwipeDecoderPrevious.kt"
# Compile the shared real grid declarations, excluding the unrelated SpatialDecoder class.
awk '/^internal class SpatialDecoder/{exit}{print}' "$root/$src/SpatialDecoder.kt" > "$out/KeyGrid.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -cp "$android" -d "$out/classes" \
 "$root/$src/TypingModel.kt" "$root/$src/NeverSuggest.kt" "$root/$src/Capitals.kt" "$root/$src/AdaptiveTouchModel.kt" \
 "$out/SwipeDecoder.kt" "$out/SwipeDecoderPrevious.kt" "$out/KeyGrid.kt" "$here/builtin-prefix/"{TypingTypes,PredictionTypes}.kt "$here/swipe-shape/"*.kt
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" \
 ly.anoma.hex.typing.SwipeReplayKt "$root/android/app/src/main/assets/typing"
if [[ ${3:-} == rank ]]; then
  kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" ly.anoma.hex.typing.RankReplayKt
fi
