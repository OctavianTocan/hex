#!/usr/bin/env bash
# Actual report implementations and Android's own JSON Java port on synthetic rows.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd);root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required};out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch" "$out/json" "$out/java";out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/keyboard/CorrectionTrace.kt
json=${ANDROID_JSON_SOURCES:?existing Android sources org/json directory required}
for file in "$json"/*.java; do
    sed -E '/^import (static )?(android|libcore|dalvik)\./d; s/@(android\.annotation\.)?(UnsupportedAppUsage|SystemApi|NonNull|Nullable|RecentlyNonNull|RecentlyNullable)(\([^)]*\))? ?//g' "$file" > "$out/json/$(basename "$file")"
done
javac --release 17 -nowarn -d "$out/java" "$out/json/"*.java
git -C "$root" show "$baseline:$src" | sed -e 's/CorrectionTrace/CorrectionTracePrevious/g' -e 's/Slip/SlipPrevious/g' > "$out/CorrectionTracePrevious.kt"
grep -q 'object CorrectionTracePrevious' "$out/CorrectionTracePrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -language-version 2.1 -jvm-target 17 -cp "$out/java" -d "$out/classes" "$out/CorrectionTracePrevious.kt" "$root/$src" "$here/correction-report/"*.kt
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$out/java" ly.anoma.hex.keyboard.ReportReplayKt
