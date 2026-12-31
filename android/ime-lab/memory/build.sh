#!/usr/bin/env bash
set -euo pipefail
: "${LAB:?dedicated SSD-backed QA workspace}" "${ANDROID_HOME:?Android SDK}" "${H4X_SYNTHETIC_PCM:?generated mono 16 kHz PCM16 speech only}"
root=$(cd "$(dirname "$0")" && pwd); out="$LAB/memory-probe"; mkdir -p "$out/classes" "$out/assets" "$out/scratch"
export TMPDIR="$out/scratch" JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$out/scratch" PATH="$ANDROID_HOME/build-tools/36.0.0:$PATH"
sdk="$ANDROID_HOME/platforms/android-36/android.jar"; cp "$H4X_SYNTHETIC_PCM" "$out/assets/synthetic.pcm"
javac --release 17 -cp "$sdk" -d "$out/classes" "$root/Probe.java"
d8 --lib "$sdk" --min-api 33 --output "$out" "$out"/classes/local/h4x/memory/*.class
aapt2 link -I "$sdk" -A "$out/assets" --manifest "$root/AndroidManifest.xml" -o "$out/base.apk"
(cd "$out" && zip -q base.apk classes.dex)
if [[ ! -f "$out/disposable.jks" ]]; then keytool -genkeypair -keystore "$out/disposable.jks" -storepass android -alias disposable -keyalg RSA -dname CN=Disposable; fi
apksigner sign --ks "$out/disposable.jks" --ks-pass pass:android --out "$out/probe.apk" "$out/base.apk"
