#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
out="${LAB:?set LAB to private workspace}/editor"
mkdir -p "$out"
export TMPDIR="$out" JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$out"
sdk="$ANDROID_HOME/platforms/android-36/android.jar"
export PATH="$ANDROID_HOME/build-tools/36.0.0:$PATH"
javac --release 17 -cp "$sdk" -d "$out" Editor.java AudioEditor.java
d8 --lib "$sdk" --min-api 30 --output "$out" "$out"/local/h4x/editor/*.class
aapt2 link -I "$sdk" --manifest AndroidManifest.xml -o "$out/base.apk"
cd "$out"
zip -q base.apk classes.dex
if [[ ! -f disposable.jks ]]; then
  keytool -genkeypair -keystore disposable.jks -storepass android -alias disposable -keyalg RSA -dname CN=Disposable
fi
apksigner sign --ks disposable.jks --ks-pass pass:android --out editor.apk base.apk
