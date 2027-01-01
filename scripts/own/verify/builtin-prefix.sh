#!/usr/bin/env bash
# Real immutable lexicon and never-suggest policy on public model assets.
# Usage: builtin-prefix.sh <exact baseline commit> <fresh SSD-backed output> [continuation|context|cached|likeliest|valid]
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh output required}
mkdir -p "$out/scratch";out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/typing
android=${ANDROID_HOME:?ANDROID_HOME required}/platforms/android-36/android.jar
git -C "$root" show "$baseline:$src/TypingModel.kt" | sed -e 's/TypingModel/TypingModelPrevious/g' -e 's/NeverSuggest/NeverSuggestPrevious/g' > "$out/TypingModelPrevious.kt"
git -C "$root" show "$baseline:$src/NeverSuggest.kt" | sed -e 's/TypingModel/TypingModelPrevious/g' -e 's/NeverSuggest/NeverSuggestPrevious/g' > "$out/NeverSuggestPrevious.kt"
grep -q 'class TypingModelPrevious' "$out/TypingModelPrevious.kt"
grep -q 'class NeverSuggestPrevious' "$out/NeverSuggestPrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -cp "$android" -d "$out/classes" \
  "$root/$src/TypingModel.kt" "$root/$src/NeverSuggest.kt" "$root/$src/Capitals.kt" \
  "$out/TypingModelPrevious.kt" "$out/NeverSuggestPrevious.kt" "$here/builtin-prefix/"*.kt
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" \
  ly.anoma.hex.typing.BuiltinReplayKt "$root/android/app/src/main/assets/typing"
if [[ ${3:-} == continuation ]]; then
    kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" \
        ly.anoma.hex.typing.ContinuationReplayKt "$root/android/app/src/main/assets/typing"
fi

if [[ ${3:-} == context ]]; then
    kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" \
        ly.anoma.hex.typing.ContextMassReplayKt "$root/android/app/src/main/assets/typing"
fi

if [[ ${3:-} == cached ]]; then
    kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" \
        ly.anoma.hex.typing.CachedMassReplayKt "$root/android/app/src/main/assets/typing"
fi

if [[ ${3:-} == likeliest ]]; then
    kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" \
        ly.anoma.hex.typing.LikeliestReplayKt "$root/android/app/src/main/assets/typing"
fi

if [[ ${3:-} == valid ]]; then
    kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" \
        ly.anoma.hex.typing.ValidWordReplayKt "$root/android/app/src/main/assets/typing"
fi
