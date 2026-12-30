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
print=$( (cd "$from" && find . -type f \( -name '*.blood' -o -path './app/*' \) | LC_ALL=C sort | xargs sha256sum; sha256sum < "$own/ears.sh"; "$blood" --version; echo "$ANDROID_NDK_HOME") | sha256sum | cut -c1-64)
[ "$(cat "$made/print" 2>/dev/null)" != "$print" ] || exit 0
rm -rf "$made"; mkdir -p "$libs" "$made/src"
cp -r "$from"/{app,ears,package.blood} "$made/src"
cd "$made/src"
# Every phone that is offered this engine has these instructions (Language.able).
sed -i 's/SDOT: bool = .*/SDOT: bool = true/' ears/cpu.blood
grep -q 'SDOT: bool = true' ears/cpu.blood || stop "ears/cpu.blood changed: SDOT isn't there."
BLOOD_CPU=cortex-a76 "$blood" build ears.door --emit cdylib --target android-arm64 -o "$libs/libears.so" > ../log 2>&1 || { cat ../log >&2; stop "Blood STT doesn't compile."; }
"$tools/aarch64-linux-android31-clang++" -std=c++17 -O2 -fPIC -shared -fvisibility=hidden -Wall -Werror -static-libstdc++ \
  -Wl,-z,max-page-size=16384 -Wl,--no-undefined -Wl,--version-script="$from/../only-jni.map" -Wl,-soname,libhexears.so \
  app/bridge.cpp -L"$libs" -lears -o "$libs/libhexears.so"
"$tools/llvm-strip" "$libs"/*.so
# What a library may ask of the phone, as for every other one (check-imports.cmake). The engine has one door of its own.
for library in "$libs"/*.so; do
  ! "$tools/llvm-nm" -D --undefined-only "$library" | grep -E ' U (fork|execlp|execve|prctl|dlopen|system)(@|$)' || stop "${library##*/} imports what no library here may."
  # Phones with memory pages of 16 KB refuse one that isn't laid out for them.
  "$tools/llvm-readelf" -lW "$library" | awk '$1 == "LOAD" && $NF != "0x4000" && $NF != "0x10000" { exit 1 }' || stop "${library##*/} is not laid out in 16 KB pages."
done
! "$tools/llvm-nm" -D --defined-only "$libs/libears.so" | awk '{ print $3 }' | grep -vE '^(ears_open|blood_[a-z_]+)$' || stop "libears.so exports more than its door."
! "$tools/llvm-nm" -D --defined-only "$libs/libhexears.so" | awk '{ print $3 }' | grep -v '^Java_' || stop "libhexears.so exports more than its door."
rm -rf "$made/src"
echo "$print" > "$made/print"
say "Compiled Blood STT, $(du -ch "$libs"/*.so | tail -n1 | cut -f1)"
