#!/usr/bin/env bash
# Actual pure KeyboardStats.report source and existing Android JSON Java port.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch" "$out/json" "$out/java"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/own/diagnostics/KeyboardStats.kt
extract(){ python3 -c 'import sys;s=sys.stdin.read(); body=s[s.index("    fun report(records: List<JSONObject>): String {"):s.rfind("\n}")]; print("package ly.anoma.hex.own\nimport org.json.JSONObject\ninternal object "+sys.argv[1]+" {\n"+body+"\n}")' "$1"; }
git -C "$root" show "$baseline:$src" | extract KeyboardStatsPrevious > "$out/KeyboardStatsPrevious.kt"
extract KeyboardStatsCurrent < "$root/$src" > "$out/KeyboardStatsCurrent.kt"
json=${ANDROID_JSON_SOURCES:?existing Android sources org/json directory required}
for file in "$json"/*.java; do
    sed -E '/^import (static )?(android|libcore|dalvik)\./d; s/@(android\.annotation\.)?(UnsupportedAppUsage|SystemApi|NonNull|Nullable|RecentlyNonNull|RecentlyNullable)(\([^)]*\))? ?//g' "$file" > "$out/json/$(basename "$file")"
done
javac --release 17 -nowarn -d "$out/java" "$out/json/"*.java
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -language-version 2.1 -jvm-target 17 -cp "$out/java" -d "$out/classes" "$out/KeyboardStatsPrevious.kt" "$out/KeyboardStatsCurrent.kt" "$here/keyboard-stats-report/ReportReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$out/java" ly.anoma.hex.own.ReportReplayKt
