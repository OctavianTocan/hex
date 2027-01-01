#!/usr/bin/env bash
# Actual TypingStats bounded-memory tally only, no Context, DB or event files.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd);root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required};out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch";out=$(cd "$out" && pwd);[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/own/diagnostics/TypingStats.kt
android=${ANDROID_HOME:?ANDROID_HOME required}/platforms/android-36/android.jar
coroutines=${KOTLIN_COROUTINES_JAR:?existing Kotlin coroutines jar required}
git -C "$root" show "$baseline:$src" | sed 's/TypingStats/TypingStatsPrevious/g' > "$out/TypingStatsPrevious.kt"
grep -q 'object TypingStatsPrevious' "$out/TypingStatsPrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -language-version 2.1 -jvm-target 17 -cp "$android:$coroutines" -d "$out/classes" "$out/TypingStatsPrevious.kt" "$root/$src" "$here/stats-key/"*.kt
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$android:$coroutines" ly.anoma.hex.own.StatsKeyReplayKt
