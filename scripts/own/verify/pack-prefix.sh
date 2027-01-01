#!/usr/bin/env bash
# Focused, local host replay of the actual production pack-prefix function.
# Use an SSD-backed output directory; no personal dictionary, audio or network.
# Usage: scripts/own/verify/pack-prefix.sh <baseline-git-commit> <output-directory> [normalization|dictation]
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../../.." && pwd)
baseline=${1:?exact baseline commit required}
out=${2:?explicit output directory required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes" || { echo "Choose a fresh output directory to avoid stale JVM classes." >&2; exit 1; }
source_file=android/app/src/main/java/ly/anoma/hex/speech/VocabularyPacks.kt
android=${ANDROID_HOME:?ANDROID_HOME required}/platforms/android-36/android.jar
test -f "$android"
git -C "$root" show "$baseline:$source_file" | sed 's/internal object VocabularyPacks {/internal object VocabularyPacksPrevious {/' > "$out/VocabularyPacksPrevious.kt"
grep -q 'internal object VocabularyPacksPrevious {' "$out/VocabularyPacksPrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -cp "$android" -d "$out/classes" \
    "$out/VocabularyPacksPrevious.kt" "$root/$source_file" "$here/pack-prefix/"*.kt
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" \
    ly.anoma.hex.speech.ReplayKt "$root/android/app/src/main/assets/packs/packs.tsv"
if [[ ${3:-} == normalization ]]; then
    kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" \
        ly.anoma.hex.speech.NormalizationReplayKt "$root/android/app/src/main/assets/packs/packs.tsv"
fi
if [[ ${3:-} == dictation ]]; then
    kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" \
        ly.anoma.hex.speech.DictationPackReplayKt "$root/android/app/src/main/assets/packs/packs.tsv"
fi
