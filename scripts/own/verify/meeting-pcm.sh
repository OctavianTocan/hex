#!/usr/bin/env bash
# Real MeetingSound.read on an artificial deterministic PCM file only.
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
