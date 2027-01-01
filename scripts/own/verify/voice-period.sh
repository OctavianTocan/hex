#!/usr/bin/env bash
# Actual VoiceTrack on deterministic artificial PCM samples, no microphone/model.
# Optional "energy" benchmarks the complete normal-level frame path.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd);root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required};out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch";out=$(cd "$out" && pwd);[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/speech/SpeechEdges.kt
git -C "$root" show "$baseline:$src" | sed -e 's/VoiceTrack/VoiceTrackPrevious/g' -e 's/SpeechEdges/SpeechEdgesPrevious/g' -e 's/SPEECH_LEAD_MS/SPEECH_LEAD_MS_PREVIOUS/g' -e 's/SPEECH_TAIL_MS/SPEECH_TAIL_MS_PREVIOUS/g' -e 's/SPEECH_GAP_MS/SPEECH_GAP_MS_PREVIOUS/g' -e 's/SPEECH_MIN_MS/SPEECH_MIN_MS_PREVIOUS/g' -e 's/speechSpan/speechSpanPrevious/g' -e 's/steadyTone/steadyTonePrevious/g' > "$out/SpeechEdgesPrevious.kt"
grep -q 'class VoiceTrackPrevious' "$out/SpeechEdgesPrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -language-version 2.1 -jvm-target 17 -d "$out/classes" "$out/SpeechEdgesPrevious.kt" "$root/$src" "$here/voice-period/"*.kt
if [[ ${3:-} == energy ]]; then
    kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.speech.EnergyReplayKt
else
    kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.speech.PeriodReplayKt
fi
