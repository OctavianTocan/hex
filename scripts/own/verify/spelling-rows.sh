#!/usr/bin/env bash
# Actual suggestion-only trie/spelling search with public language assets and synthetic mistypes.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/typing; android=${ANDROID_HOME:?ANDROID_HOME required}/platforms/android-36/android.jar
git -C "$root" show "$baseline:$src/SpellingChoices.kt" | sed 's/SpellingChoices/SpellingChoicesPrevious/g' > "$out/SpellingChoicesPrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -cp "$android" -d "$out/classes" \
 "$root/$src/TypingModel.kt" "$root/$src/NeverSuggest.kt" "$root/$src/Capitals.kt" "$root/$src/SpellingChoices.kt" \
 "$out/SpellingChoicesPrevious.kt" "$here/builtin-prefix/"{TypingTypes,PredictionTypes}.kt "$here/spelling-rows/"*.kt
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" ly.anoma.hex.typing.SpellingReplayKt "$root/android/app/src/main/assets/typing"
if [[ ${3:-} == beam ]]; then
  kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" ly.anoma.hex.typing.BeamReplayKt
fi
