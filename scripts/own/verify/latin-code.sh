#!/usr/bin/env bash
# Exhaustive UTF16 code parity for all seven bundled language models plus measured lookups.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/typing
android=${ANDROID_HOME:?ANDROID_HOME required}/platforms/android-36/android.jar
for name in TypingModel NeverSuggest; do
  git -C "$root" show "$baseline:$src/$name.kt" | sed -e 's/TypingModel/TypingModelPrevious/g' -e 's/NeverSuggest/NeverSuggestPrevious/g' > "$out/${name}Previous.kt"
done
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -cp "$android" -d "$out/classes" \
 "$root/$src/TypingModel.kt" "$root/$src/NeverSuggest.kt" "$root/$src/Capitals.kt" \
 "$out/TypingModelPrevious.kt" "$out/NeverSuggestPrevious.kt" "$here/builtin-prefix/"{TypingTypes,PredictionTypes}.kt "$here/spatial-choice/LatinCodeReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" \
 ly.anoma.hex.typing.LatinCodeReplayKt "$root/android/app/src/main/assets/typing"
