#!/usr/bin/env bash
# Actual learning decision, cancellation state and public model callback policy. No provider operations.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/typing; android=${ANDROID_HOME:?ANDROID_HOME required}/platforms/android-36/android.jar
# Compile actual isolated old/new classes, with the exact production startsSentence body and bound.
git -C "$root" show "$baseline:$src/LearnedWords.kt" | sed -e 's/LearnedWords/LearnedWordsPrevious/g' -e 's/PendingKeep/PendingKeepPrevious/g' -e 's/PersonalDictionary/PersonalDictionaryPrevious/g' > "$out/LearnedWordsPrevious.kt"
# Optional exact helper revision isolates learning changes from a later suffix optimization.
helper=${3:-HEAD}
{ printf 'package ly.anoma.hex.typing\ninternal object TypingWord {\n'; git -C "$root" show "$helper:$src/TypingWord.kt" | sed -n '/^        const val MAX_LENGTH = /p'; git -C "$root" show "$helper:$src/TypingWord.kt" | sed -n '/^        fun startsSentence(before: String): Boolean {/,/^        }/p'; printf '}\ninternal interface Lexicon { val size:Int; fun length(word:Int):Int; fun child(lo:Int,hi:Int,depth:Int,code:Int):Long }\n'; } > "$out/TypingTypes.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -cp "$android" -d "$out/classes" \
 "$root/$src/TypingModel.kt" "$root/$src/NeverSuggest.kt" "$root/$src/Capitals.kt" "$root/$src/LearnedWords.kt" \
 "$out/LearnedWordsPrevious.kt" "$out/TypingTypes.kt" "$here/builtin-prefix/PredictionTypes.kt" "$here/learning-hotpath/LearningReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" \
 ly.anoma.hex.typing.LearningReplayKt "$root/android/app/src/main/assets/typing"
