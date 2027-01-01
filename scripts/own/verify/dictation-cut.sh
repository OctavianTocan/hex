#!/usr/bin/env bash
# Real RecordingSilence quietest cut, synthetic PCM data only.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd);root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required};out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch";out=$(cd "$out" && pwd);[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/speech/RecordingSilence.kt
git -C "$root" show "$baseline:$src" | sed -e 's/SILENCED_MS/SILENCED_MS_PREVIOUS/g' -e 's/MIC_MUTED_NOTE/MIC_MUTED_NOTE_PREVIOUS/g' -e 's/Silenced/SilencedPrevious/g' -e 's/QUIET/QUIET_PREVIOUS/g' -e 's/speechBreak/speechBreakPrevious/g' -e 's/quietest/quietestPrevious/g' > "$out/RecordingSilencePrevious.kt"
grep -q 'fun quietestPrevious' "$out/RecordingSilencePrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -language-version 2.1 -jvm-target 17 -d "$out/classes" "$out/RecordingSilencePrevious.kt" "$root/$src" "$here/dictation-cut/CutReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.speech.CutReplayKt
