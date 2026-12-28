#!/usr/bin/env bash
# Run from the repository root after compiling app:compileOwnKotlin.
set -euo pipefail
export data="$(realpath "${1:?directory with prepared language splits}")"
export assets=android/app/src/main/assets
src=android/app/src/main/java/ly/anoma/hex/own/prediction
classes=android/app/build/tmp/kotlin-classes/own
export cpbase="$classes:android/app/build/intermediates/compile_and_runtime_not_namespaced_r_class_jar/own/processOwnResources/R.jar:$ANDROID_HOME/platforms/android-36/android.jar"
kotlinc -cp "$cpbase" -Xfriend-paths="$classes" scripts/own/dialog/Candidates.kt "$src/Conversation.kt" "$src/PhraseGate.kt" -include-runtime -d "$data/candidates.jar"
for lang in en es fr de pt; do
    java -Xmx680m -cp "$data/candidates.jar:$cpbase" ly.anoma.hex.own.CandidatesKt "$lang" "$data/$lang.dev" "$assets" "$data/$lang.dev.rows"
done
OPENBLAS_NUM_THREADS=1 OMP_NUM_THREADS=3 python3 scripts/own/dialog/fit.py
python3 scripts/own/dialog/openers.py "$data" "$assets/nets"
