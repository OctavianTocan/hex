#!/usr/bin/env bash
# Real immutable language models and exact contextual group scores, public/synthetic inputs only.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/typing; android=${ANDROID_HOME:?ANDROID_HOME required}/platforms/android-36/android.jar
git -C "$root" show "$baseline:$src/ContextWords.kt" | sed 's/ContextWords/ContextWordsPrevious/g' > "$out/ContextWordsPrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -cp "$android" -d "$out/classes" \
 "$root/$src/TypingModel.kt" "$root/$src/NeverSuggest.kt" "$root/$src/Capitals.kt" "$root/$src/ContextWords.kt" \
 "$out/ContextWordsPrevious.kt" "$here/builtin-prefix/"{TypingTypes,PredictionTypes}.kt "$here/context-choice/ContextReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" ly.anoma.hex.typing.ContextReplayKt "$root/android/app/src/main/assets/typing"
