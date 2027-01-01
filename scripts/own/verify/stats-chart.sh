#!/usr/bin/env bash
# Actual pure stats snapshot helper and previous ActivityRecap expressions.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch" "$out/json" "$out/java"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/own/diagnostics/TypingStats.kt
page=android/app/src/main/java/ly/anoma/hex/own/settings/TypingStatsPage.kt
extract(){ python3 -c 'import sys; s=sys.stdin.read(); body=s[s.index("    data class Tally"):s.index("    private val worker")]; word=s[s.index("    private fun wordKind"):s.index("\n",s.index("    private fun wordKind"))]; p=s[s.index("    enum class Period"):s.index("\n",s.index("    enum class Period"))]; print("package ly.anoma.hex.own\nimport org.json.JSONArray\nimport org.json.JSONObject\ninternal object "+sys.argv[1]+" {\n"+p+"\n"+body+word+"\n}")' "$1"; }
git -C "$root" show "$baseline:$src" | extract TypingStatsPrevious > "$out/TypingStatsPrevious.kt"
extract TypingStatsCurrent < "$root/$src" > "$out/TypingStatsCurrent.kt"
git -C "$root" show "$baseline:$page" | python3 -c 'import sys; s=sys.stdin.read(); a=s.index("val points=remember(tally,period){")+len("val points=remember(tally,period){"); b=s.index("}}\n        ActivityChart",a)+1; body=s[a:b].replace("TypingStats.Period","TypingStatsPrevious.Period"); i=s.index("val days=tally.rows")+len("val days="); j=s.index("\n",i); print("package ly.anoma.hex.own\ninternal fun oldPoints(tally:TypingStatsPrevious.Snapshot,period:TypingStatsPrevious.Period):List<Long> = "+body+"\ninternal fun oldDays(tally:TypingStatsPrevious.Snapshot):Int = "+s[i:j])' > "$out/OldChart.kt"
json=${ANDROID_JSON_SOURCES:?existing Android sources org/json directory required}
for file in "$json"/*.java; do
    sed -E '/^import (static )?(android|libcore|dalvik)\./d; s/@(android\.annotation\.)?(UnsupportedAppUsage|SystemApi|NonNull|Nullable|RecentlyNonNull|RecentlyNullable)(\([^)]*\))? ?//g' "$file" > "$out/json/$(basename "$file")"
done
javac --release 17 -nowarn -d "$out/java" "$out/json/"*.java
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -language-version 2.1 -jvm-target 17 -cp "$out/java" -d "$out/classes" "$out/TypingStatsPrevious.kt" "$out/TypingStatsCurrent.kt" "$out/OldChart.kt" "$here/stats-chart/ChartReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes:$out/java" ly.anoma.hex.own.ChartReplayKt
