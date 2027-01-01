#!/usr/bin/env bash
# Actual old and current production tap scorer on bundled public language models.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/typing
android=${ANDROID_HOME:?ANDROID_HOME required}/platforms/android-36/android.jar
# Share unchanged KeyGrid/KeyPoint/KeyRect declarations; rename only old spatial class.
{ printf 'package ly.anoma.hex.typing\nimport java.text.Normalizer\n'; git -C "$root" show "$baseline:$src/SpatialDecoder.kt" | sed -n '/^internal class SpatialDecoder/,$p' | sed 's/SpatialDecoder/SpatialDecoderPrevious/g'; } > "$out/SpatialDecoderPrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -cp "$android" -d "$out/classes" \
  "$root/$src/TypingModel.kt" "$root/$src/NeverSuggest.kt" "$root/$src/Capitals.kt" "$root/$src/SpatialDecoder.kt" \
  "$root/$src/PersonalWords.kt" "$root/$src/ShiftedHand.kt" "$root/$src/AdaptiveTouchModel.kt" \
  "$out/SpatialDecoderPrevious.kt" "$here/spatial-choice/"{PackType,PredictionTypes,SpatialReplay,TypingTypes}.kt
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" \
  ly.anoma.hex.typing.SpatialReplayKt "$root/android/app/src/main/assets/typing"
