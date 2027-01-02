#!/usr/bin/env bash
# Builds the signed app from the last commit. Its number is that commit's time in minutes since 1970. With `builder` in
# server.env that computer builds it. The signing key stays here.
source "$(dirname "$0")/env.sh"
[ -f "$key/keystore.properties" ] || stop "The signing key is missing: $key. Phones refuse a version signed with another one."
[ -z "$(g status --porcelain --untracked-files=no)" ] || stop "Commit the changes first."
new=$(g ls-files --others --exclude-standard android/app/src android/annotate crates resources/audio/sounds)
[ -z "$new" ] || stop "These files are in no commit: $new"
# The private receipt refers to reviewed exact QA source, not a plan or generic proof claim.
prepared="$root/android/app/build/own-verification.json"
python3 -I "$own/verify/release_receipt.py" check-source --prepared "$prepared" || stop "Prepare exact QA evidence first: python3 scripts/own/verify/release_receipt.py prepare --candidate <tested-revision> --evidence <tracked-report.md> --out android/app/build/own-verification.json"

# Until this one is finished there is nothing to publish.
rm -f "$out/version"
code=$(( $(g log -1 --format=%ct) / 60 ))
upstream=$(sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' "$root/android/app/build.gradle.kts" | head -n1)
name=$upstream-$(date -u -d "@$((code * 60))" +%Y.%m.%d-%H%M)
# The themes come from our T3 Code Reader, which reads them from OpenCode. Without it the last ones stay.
themes=$(ls "$root"/../*t3code-reader/packages/shared/src/reader/openCodeThemes.data.ts 2>/dev/null | head -n1 || true)
[ -z "$themes" ] || node "$own/themes.mjs" "$themes"
node "$own/models.mjs"
g diff --quiet || stop "The lists of themes or models changed: look at them and commit."
apk=$out/app-own.apk
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -n1)
# Only the previously published feed can tell us which earlier builds shipped.
# A rebuild uses the last one that was fetched if the download host is offline.
history=app/build/generated/own-changelog/h4x-changelog.json
mkdir -p "$root/android/${history%/*}"
previous="$root/android/app/build/previous-release.json"
if curl --max-time 20 --max-filesize 100000 -fsS "${address}latest.json" -o "$previous.part"; then mv "$previous.part" "$previous"
else [ -f "$previous" ] || stop "The list of earlier versions can't be fetched."; fi
python3 -I "$own/changelog.py" "$code" "$name" < "$previous" > "$root/android/$history"
bash "$own/ears.sh"
ears=app/build/generated/own-ears/arm64-v8a
ask=(-PhexFeedbackKey= -PownBuild="$code" -PownName="$name" -PownServer="$address" -PownChangelog=true -PownEars=true -PownAnnotationShareOrigin=https://h4x-annotation-share.octa-i.workers.dev/ assembleOwn)
if [ -z "${builder:-}" ]; then
  (cd "$root/android" && ./gradlew --console=plain -q -Dorg.gradle.java.home="$JAVA_HOME" "${ask[@]}")
else
  # The connection may break off, so every step can be asked for again, and Gradle runs there by itself.
  again() { for _ in 1 2 3 4 5; do if "$@"; then return; fi; echo "Once more: $1" >&2; sleep 10; done; stop "The builder can't be reached."; }
  there() { timeout "${wait:-120}" tailscale ssh "$builder" "$1"; }
  # What is no longer in the repository goes there too; what Gradle keeps for the next time stays.
  sources() { g archive HEAD android resources/audio/sounds crates/capture/src crates/router/src | wait=900 there "mkdir -p hex-own-build && cd hex-own-build && rm -rf android/app/src android/annotate crates resources && tar x"; }
  changes() { there "cd hex-own-build/android && mkdir -p ${history%/*} && cat > $history" < "$root/android/$history"; }
  engine() { tar c -C "$root/android" "$ears" | wait=900 there "cd hex-own-build/android && rm -rf $ears && tar x"; }
  orders() { printf '%s\n' 'cd ~/hex-own-build/android && rm -rf app/build/outputs/apk' 'export ANDROID_HOME=$HOME/Android/Sdk JAVA_HOME=$HOME/opt/jdk-21' \
    "./gradlew --no-daemon --console=plain -q $(printf '%q ' "${ask[@]}") > ../build.txt 2>&1; echo \$? > ../done-$run" | there "cat > hex-own-build/run.sh"; }
  # Only the first time it is asked for: a second Gradle would work on the same files.
  begin() { there "cd hex-own-build && mkdir run-$run 2> /dev/null && rm -f build.txt && setsid nohup bash run.sh > /dev/null 2>&1 & sleep 2" < /dev/null; }
  packed() { sum=$(there "cd hex-own-build && tar c -C android/app/build/outputs/apk/own . > own.tar && sha256sum < own.tar" < /dev/null) && [ -n "$sum" ]; }
  fetched() { wait=1800 there "cat hex-own-build/own.tar" < /dev/null > "$root/android/app/build/own.tar" && [ "$(sha256sum < "$root/android/app/build/own.tar")" = "$sum" ]; }
  run=$code-$$
  again sources; again changes; again engine; again orders; again begin
  for _ in $(seq 360); do
    ended=$(there "cat hex-own-build/done-$run 2> /dev/null" < /dev/null || true)
    [ -z "$ended" ] || break
    sleep 10
  done
  there "cat hex-own-build/build.txt; rm -rf hex-own-build/run-* hex-own-build/done-*" < /dev/null || true
  [ "${ended:-}" = 0 ] || stop "Gradle on the builder: ${ended:-not done after an hour}"
  again packed; again fetched
  rm -rf "$out"; mkdir -p "$out"
  tar x -C "$out" < "$root/android/app/build/own.tar"; rm "$root/android/app/build/own.tar"
  for one in "$out"/baselineProfiles/*/app-own-unsigned.dm; do [ ! -f "$one" ] || mv "$one" "${one%-unsigned.dm}.dm"; done
  secret() { sed -n "s/^$1=//p" "$key/keystore.properties"; }
  OWN_PASS=$(secret storePassword) "$tools/apksigner" sign --ks "$key/$(secret storeFile)" --ks-key-alias "$(secret keyAlias)" \
    --ks-pass env:OWN_PASS --key-pass env:OWN_PASS --out "$apk" "$out/app-own-unsigned.apk"
  rm "$out/app-own-unsigned.apk"
fi
"$tools/apksigner" verify "$apk"
# A library that is loaded but not packed (externalNativeBuild's targets) would only be missed on the phone.
packed=$(unzip -Z1 "$apk" 'lib/*')
for library in $(grep -rhoE 'loadLibrary\("[a-z]+"\)' "$root/android/app/src/main/java" | cut -d'"' -f2 | sort -u); do
  grep -q "/lib$library.so$" <<< "$packed" || stop "The app loads lib$library.so but it isn't in the build."
done
python3 -I "$own/verify/native_names.py" "$apk" "$tools/dexdump" || stop "The app and its libraries would miss each other."
# Play Protect refuses apps from outside Google Play that declare one of these.
declares=$("$tools/aapt2" dump xmltree --file AndroidManifest.xml "$apk")
if grep -E 'BIND_ACCESSIBILITY_SERVICE|BIND_NOTIFICATION_LISTENER_SERVICE|(READ|RECEIVE)_SMS' <<< "$declares"; then stop "Play Protect would refuse this app."; fi
badging=$("$tools/aapt2" dump badging "$apk")
identity=$(python3 -I "$own/verify/apk_identity.py" <<< "$badging") || stop "Read the exact signed APK package and minimum SDK before release."
read -r package minimum <<< "$identity"
printf '%s\n%s\n%s\n' "$code" "$name" "$(g rev-parse HEAD)" > "$out/version"
python3 -I "$own/verify/release_receipt.py" attest --prepared "$prepared" --receipt "$out/release-verification.json" --apk "$apk" --version-file "$out/version" --package "$package" --min-sdk "$minimum" --changelog true --ears true || { rm -f "$out/version"; stop "The exact signed own APK did not match its QA evidence. Rebuild only after repairing the named mismatch."; }

say "Built $name ($code), $(du -h "$apk" | cut -f1)"
