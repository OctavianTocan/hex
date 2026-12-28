#!/usr/bin/env bash
# Run from the repository root with the prepared public corpus outside the tree.
# The APK must already compile. The older phrase and dialog tables are inputs.
set -euo pipefail
data=$(realpath "${1:?directory with training, development and held-out splits}")
work="$data/context"
src=android/app/src/main/java/ly/anoma/hex/own/prediction
assets=android/app/src/main/assets
dialog=scripts/own/dialog
classes=android/app/build/tmp/kotlin-classes/own
cpbase="$classes:android/app/build/intermediates/compile_and_runtime_not_namespaced_r_class_jar/own/processOwnResources/R.jar:$ANDROID_HOME/platforms/android-36/android.jar"
export OPENBLAS_NUM_THREADS=1 OMP_NUM_THREADS=2 PYTHONDONTWRITEBYTECODE=1
mkdir -p "$work/nets"
python3 "$dialog/documents.py" "$data" "$work"
python3 "$dialog/long_drafts.py" "$data" "$work" dev
python3 "$dialog/long_drafts.py" "$data" "$work" held
c++ -O3 -std=c++17 "$dialog/context.cpp" -o "$work/builder"
kotlinc -cp "$cpbase" -Xfriend-paths="$classes" "$dialog"/{ContextRows,ReplayContext}.kt \
    "$src"/{Conversation,ConversationRank,ContextModel,DraftNetwork,DraftRecall,PhraseGate,FirstWords}.kt \
    -include-runtime -d "$work/runner.jar"
for lang in en es fr de pt; do
    "$work/builder" "$assets/nets/context-$lang.bin" <"$data/$lang.train"
    threads=2
    if [[ $lang == en ]]; then threads=3; fi
    python3 "$dialog/train_memory.py" "$work" "$data" "$lang" --threads "$threads"
    cp "$work/nets/memory-$lang.bin" "$assets/nets/"
    java -Xmx840m -XX:ActiveProcessorCount=2 -cp "$work/runner.jar:$cpbase" ly.anoma.hex.own.ContextRowsKt \
        "$lang" "$data/$lang.dev" "$assets" "$work/$lang.context.rows"
    python3 "$dialog/fit_context.py" "$work" "$lang"
    cp "$work/nets/wide-$lang.bin" "$assets/nets/"
    for mode in full short base; do
        java -Xmx840m -XX:ActiveProcessorCount=2 -cp "$work/runner.jar:$cpbase" ly.anoma.hex.own.ReplayContextKt \
            "$lang" "$data/$lang.held" "$assets" "$mode" >"$work/$lang-$mode.tsv"
    done
    if [[ -s "$work/$lang.held.drafts" ]]; then
        for mode in full short clause base; do
            java -Xmx840m -XX:ActiveProcessorCount=2 -cp "$work/runner.jar:$cpbase" ly.anoma.hex.own.ReplayContextKt \
                "$lang" "$work/$lang.held.drafts" "$assets" "$mode" >"$work/$lang-draft-$mode.tsv"
        done
    fi
done
