#!/usr/bin/env bash
# Actual pure DictationPlan and DictationStep classes. Synthetic transcripts only, no writer or prefs access.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/own/writing
{ printf 'package ly.anoma.hex.own\n'; sed -n '/^internal data class DictationStep/,/^internal class DictationProcess/{ /^internal class DictationProcess/d; p; }' "$root/$src/DictationProcess.kt"; } > "$out/DictationPlan.kt"
{ printf 'package ly.anoma.hex.own\n'; git -C "$root" show "$baseline:$src/DictationProcess.kt" | sed -n '/^internal data class DictationStep/,/^internal class DictationProcess/{ /^internal class DictationProcess/d; p; }' | sed -e 's/DictationStep/DictationStepPrevious/g' -e 's/DictationPlan/DictationPlanPrevious/g'; } > "$out/DictationPlanPrevious.kt"
{ printf 'package ly.anoma.hex.own\ninternal object Rewriter {\n'; sed -n '/^    const val LONGEST = /p' "$root/$src/Rewriter.kt"; printf '}\ninternal enum class Writer(val grammarOnly:Boolean,val model:Model) { FIXTURE(false,Model("unused")); data class Model(val name:String) }\n'; } > "$out/WriterTypes.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -d "$out/classes" "$out/DictationPlan.kt" "$out/DictationPlanPrevious.kt" "$out/WriterTypes.kt" "$here/dictation-accept/DictationAcceptReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.own.DictationAcceptReplayKt
