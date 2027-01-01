#!/usr/bin/env bash
# Compiles Blood STT (android/app/src/main/cpp/ears) for phones: libears.so, the engine, and libhexears.so, its door to Kotlin.
# Gradle packs them when it is asked to with -PownEars=true. Its compiler is on this computer only, so this runs here and the
# result goes to the one that builds the rest. Prints nothing when nothing changed.
source "$(dirname "$0")/env.sh"
from=$root/android/app/src/main/cpp/ears
made=$root/android/app/build/generated/own-ears
libs=$made/arm64-v8a
blood=${BLOOD:-$HOME/.blood/bin/blood}
[ -x "$blood" ] || stop "Blood 0.0.25 is missing: $blood. It compiles Blood STT."
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/$(sed -n 's/.*ndkVersion = "\([^"]*\)".*/\1/p' "$root/android/app/build.gradle.kts")
tools=$(ls -d "$ANDROID_NDK_HOME"/toolchains/llvm/prebuilt/*/bin | head -n1)
print=$( (cd "$from" && find . -type f \( -name '*.blood' -o -path './app/*' \) | LC_ALL=C sort | xargs sha256sum; sha256sum < "$own/ears.sh"; sha256sum < "$own/verify/arm64_ears.py"; sha256sum < "$from/../only-jni.map"; "$blood" --version; echo "$ANDROID_NDK_HOME") | sha256sum | cut -c1-64)
[ "$(cat "$made/print" 2>/dev/null)" != "$print" ] || exit 0
rm -rf "$made"; mkdir -p "$libs" "$made/src"
cp -r "$from"/{app,ears,package.blood} "$made/src"
cd "$made/src"
# Only the selected pair is loaded in the app. A baseline phone must not load a
# shared object whose initialisers or maths target a newer CPU. No second weights.
compile() {
  local cpu=$1 use_dot=$2 engine=ears$3 door=hexears$3
  sed -i "s/SDOT: bool = .*/SDOT: bool = $use_dot/" ears/cpu.blood
  grep -q "SDOT: bool = $use_dot" ears/cpu.blood || stop "Missing SDOT switch."
  BLOOD_CPU="$cpu" "$blood" build ears.door --emit cdylib --target android-arm64 -o "$libs/lib$engine.so" > "../build-$cpu.log" 2>&1 ||
    { cat "../build-$cpu.log" >&2; stop "Blood STT for $cpu didn't compile."; }
  "$tools/aarch64-linux-android29-clang++" -std=c++17 -O2 -fPIC -shared -fvisibility=hidden -Wall -Werror -static-libstdc++ \
    -Wl,-z,max-page-size=16384 -Wl,--no-undefined -Wl,--version-script="$from/../only-jni.map" -Wl,-soname,"lib$door.so" \
    app/bridge.cpp -L"$libs" -l"$engine" -landroid -o "$libs/lib$door.so"
  "$tools/llvm-readelf" -d "$libs/lib$engine.so" | grep -qF "Library soname: [lib$engine.so]" || stop "Unexpected engine name ($engine)."
  "$tools/llvm-readelf" -d "$libs/lib$door.so" | grep -qF "Shared library: [lib$engine.so]" || stop "Wrong linked engine ($door)."
}
compile cortex-a76 true ""
compile generic false base
"$tools/llvm-strip" "$libs"/*.so
# Phones with memory pages of 16 KB refuse one that isn't laid out for them. What it imports and exports, Gradle checks (check-imports.cmake).
for library in "$libs"/*.so; do
  "$tools/llvm-readelf" -lW "$library" | awk '$1 == "LOAD" && $NF != "0x4000" && $NF != "0x10000" { exit 1 }' || stop "${library##*/} is not laid out in 16 KB pages."
done
python3 -I "$own/verify/arm64_ears.py" "$tools" "$libs"
rm -rf "$made/src"
echo "$print" > "$made/print"
say "Compiled Blood STT, $(du -ch "$libs"/*.so | tail -n1 | cut -f1)"
