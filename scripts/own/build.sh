#!/usr/bin/env bash
# Builds the signed app from the last commit. Its number is that commit's time in minutes since 1970.
source "$(dirname "$0")/env.sh"
[ -f "$key/keystore.properties" ] || stop "The signing key is missing: $key. Phones refuse a version signed with another one."
[ -z "$(g status --porcelain --untracked-files=no)" ] || stop "Commit the changes first."
code=$(( $(g log -1 --format=%ct) / 60 ))
upstream=$(sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' "$root/android/app/build.gradle.kts" | head -n1)
name=$upstream-$(date -u -d "@$((code * 60))" +%Y.%m.%d-%H%M)
# The themes come from our T3 Code Reader, which reads them from OpenCode. Without it the last ones stay.
themes=$(ls "$root"/../*t3code-reader/packages/shared/src/reader/openCodeThemes.data.ts 2>/dev/null | head -n1 || true)
[ -z "$themes" ] || node "$own/themes.mjs" "$themes"
node "$own/models.mjs"
g diff --quiet || stop "The lists of themes or models changed: look at them and commit."
(cd "$root/android" && ./gradlew --console=plain -q -Dorg.gradle.java.home="$JAVA_HOME" -PhexFeedbackKey= \
  -PownBuild="$code" -PownName="$name" -PownServer="$address" assembleOwn)
apk=$out/app-own.apk
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -n1)
"$tools/apksigner" verify "$apk"
# Play Protect refuses apps from outside Google Play that declare one of these.
declares=$("$tools/aapt2" dump xmltree --file AndroidManifest.xml "$apk")
if grep -E 'BIND_ACCESSIBILITY_SERVICE|BIND_NOTIFICATION_LISTENER_SERVICE|(READ|RECEIVE)_SMS' <<< "$declares"; then stop "Play Protect would refuse this app."; fi
printf '%s\n%s\n' "$code" "$name" > "$out/version"
say "Built $name ($code), $(du -h "$apk" | cut -f1)"
