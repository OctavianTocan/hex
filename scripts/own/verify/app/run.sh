#!/bin/bash
# Checks h4x's own rules on the code that goes into the app, for every case up to a limit.
#   scripts/own/verify/app/run.sh [DEPTH] [OUT]
# builds the app's classes, compiles the checks into OUT (android/build/h4x-verify) and runs them all, with every order of up to DEPTH (3) steps
# at the keys: 3 takes three minutes, 4 and more of everything else fifteen. DEPTH 0 only compiles; OUT/classpath is then what to run one with (java -cp). Needs
# ANDROID_HOME, JAVA_HOME (21) and kotlinc.
#   Typing    the keyboard's engine: letters, spaces, marks, corrections, undo, picks, dictation, taps, late reports, the app itself
#   Slide     hold and slide to delete
#   Settings  settings files: every value, every pair, every way that saving can fail or be cut short
#   Rules     replacing text, meetings, voice edits, vocabulary packs, the strip, where speech starts
#   Dictation a dictation from the microphone's blocks to the text, with models that are slow or fail
#   Words     digits inside a word, the likely next key, corrections, spelling, grammar, spacing, names for voices, the order of the models
#   Models    one downloaded model for each task: every order of choosing, downloading, giving up, deleting and meetings
#   toml.py   the settings file's reader against Python's
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../../.." && pwd)
depth=${1:-3}; out=$(realpath -m "${2:-$root/android/build/h4x-verify}")
sdk=${ANDROID_HOME:-$HOME/Android/Sdk}; java=${JAVA_HOME:+$JAVA_HOME/bin/}java
mkdir -p "$out/java" "$out/kotlin" "$out/json"
(cd "$root/android" && ./gradlew --console=plain -q -I "$here/classpath.gradle" -PclasspathFile="$out/app.txt" ${GRADLE_ARGS:-} ownClasspath)
paths=$(paste -sd: "$out/app.txt"); friend=$(grep -m1 "runtime_app_classes_jar.*jar$" "$out/app.txt")
# Android's own JSON, as the tests' Android has it without its insides.
json=${ANDROID_JSON_SOURCES:-}
if [ -z "$json" ]; then json=$(ls -d "$sdk"/sources/android-*/org/json | sort -V | tail -1); fi
for file in "$json"/*.java; do
    sed -E '/^import (static )?(android|libcore|dalvik)\./d; s/@(android\.annotation\.)?(UnsupportedAppUsage|SystemApi|NonNull|Nullable|RecentlyNonNull|RecentlyNullable)(\([^)]*\))? ?//g' "$file" > "$out/json/$(basename "$file")"
done
"${java}c" --release 17 -nowarn -d "$out/java" $(find "$here/android" "$out/json" -name '*.java')
JAVA_OPTS="-Djava.io.tmpdir=$out" kotlinc -nowarn -jvm-target 17 -Xfriend-paths="$friend" -cp "$out/java:$paths" -d "$out/kotlin" "$here"/*.kt
echo "$out/kotlin:$out/java:$paths" > "$out/classpath"
[ "$depth" -gt 0 ] || exit 0

assets=$root/android/app/src/main/assets; failed=0
check() { nice "$java" -Xmx2g -XX:+UseSerialGC -cp "$(cat "$out/classpath")" "ly.anoma.hex.verify.$@"; }
parts=$(($(nproc) * 3 / 4)); jobs=()
for ((i = 0; i < parts; i++)); do check Typing "$assets" "$depth" "$i" "$parts" > "$out/typing-$i.txt" 2>&1 & jobs+=($!); done
for job in "${jobs[@]}"; do wait "$job" || failed=1; done
grep -h -A9 '^BROKEN\|^Exception' "$out"/typing-*.txt | head -60 || true
cat "$out"/typing-*.txt | awk '/ runs, .* broken/ {r += $1; b += $3} END {print r " orders at the keys, " b " broken"}'
check Slide "$assets" 5 || failed=1
check SelectionCheck || failed=1
check HintCheck "$assets" || failed=1
check FloatingCheck || failed=1
check PlaybackCheck || failed=1
python3 "$root/scripts/own/verify/playback_contracts.py" || failed=1
check SchemaInventory "$assets" > "$out/settings-inventory.json" || failed=1
python3 "$root/scripts/own/verify/settings_inventory_contracts.py" --inventory "$out/settings-inventory.json" --guide "$root/skills/h4x-settings/references/settings.md" || failed=1
python3 "$root/scripts/own/settings-reference.py" --check || failed=1
check UpdateCheck || failed=1
check Settings "$assets" || failed=1
check VoiceRecovery "$out" || failed=1
check Rules "$assets" "$out" || failed=1
check Recording "$out" || failed=1
python3 "$root/scripts/own/verify/recording_contracts.py" || failed=1
check Dictation $((depth > 3 ? 1 : 10)) || failed=1
check Words "$assets" $((depth > 3 ? 1500 : 400)) || failed=1
check Models "$assets" "$out" $((depth > 3 ? 40 : 6)) || failed=1
nice python3 -I "$here/toml.py" "$out/classpath" "$java" 4 || failed=1
exit $failed
