#!/usr/bin/env bash
# Real MeetingSound.read and quietest-window on artificial PCM only.
# Optional "quietest" uses the exact former loop extracted from MeetingWords;
# "segment" compares the former production trim/pad expression.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd);root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required};out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch";out=$(cd "$out" && pwd);[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/own/meeting
android=${ANDROID_HOME:?ANDROID_HOME required}/platforms/android-36/android.jar
git -C "$root" show "$baseline:$src/MeetingSound.kt" | sed 's/MeetingSound/MeetingSoundPrevious/g' > "$out/MeetingSoundPrevious.kt"
grep -q 'object MeetingSoundPrevious' "$out/MeetingSoundPrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -language-version 2.1 -jvm-target 17 -cp "$android" -d "$out/classes" "$out/MeetingSoundPrevious.kt" "$root/$src/MeetingSound.kt" "$root/$src/MeetingRules.kt" "$here/meeting-pcm/PcmReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android" ly.anoma.hex.own.PcmReplayKt "$out"
if [[ ${3:-} == quietest ]]; then
    # The exact prior nested loop minus its file read and constant file offset.
    { echo 'package ly.anoma.hex.own'; echo 'import ly.anoma.hex.own.MeetingRules.RATE'; echo 'internal fun quietestPrevious(pcm:ShortArray):Int {';
      git -C "$root" show "$baseline:$src/MeetingWords.kt" | sed -n '/val wide = RATE \/ 5/,/return from + at + wide \/ 2/p' | sed 's/return from + at/return at/'; echo '}'; } > "$out/QuietestPrevious.kt"
    grep -q 'var best = Long.MAX_VALUE' "$out/QuietestPrevious.kt"
    JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -language-version 2.1 -jvm-target 17 -d "$out/quietest" "$root/$src/MeetingRules.kt" "$out/QuietestPrevious.kt" "$here/meeting-pcm/QuietestReplay.kt"
    kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/quietest" ly.anoma.hex.own.QuietestReplayKt
fi

if [[ ${3:-} == segment ]]; then
    JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -language-version 2.1 -jvm-target 17 -d "$out/segment" "$root/$src/MeetingRules.kt" "$root/android/app/src/main/java/ly/anoma/hex/speech/SpeechEdges.kt" "$here/meeting-pcm/SegmentReplay.kt"
    kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/segment" ly.anoma.hex.own.SegmentReplayKt
fi
