#!/usr/bin/env bash
# Writes assets/espeak: what eSpeak-ng 1.52 knows about the sounds of the languages Kokoro, Kitten, Chotu and sanoTTS speak (own/speech/Voices.kt). It is made
# by eSpeak's own program on this computer, which an Android build can't run. Run: bash scripts/own/espeak.sh
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd); out=$root/android/app/src/main/assets/espeak
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
curl -fsSL -o "$work/espeak.tgz" https://codeload.github.com/espeak-ng/espeak-ng/tar.gz/refs/tags/1.52.0
echo "bb4338102ff3b49a81423da8a1a158b420124b055b60fa76cfb4b18677130a23  $work/espeak.tgz" | sha256sum -c --quiet
mkdir "$work/source"; tar xzf "$work/espeak.tgz" -C "$work/source" --strip-components=1
cmake -S "$work/source" -B "$work/build" -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5 -DBUILD_SHARED_LIBS=OFF -DBUILD_TESTING=OFF \
  -DUSE_ASYNC=OFF -DUSE_LIBPCAUDIO=OFF -DUSE_MBROLA=OFF -DUSE_SPEECHPLAYER=OFF -DESPEAK_BUILD_MANPAGES=OFF > /dev/null
cmake --build "$work/build" --target data --parallel 4 > /dev/null
rm -rf "$out"
for file in phontab phondata phonindex intonations {da,de,en,es,fi,fr,it,nl,pt,ro,sv,tr}_dict lang/gmw/{de,en,en-US,en-GB-x-rp,nl} lang/gmq/{da,sv} lang/trk/tr lang/urj/fi lang/roa/{es,es-419,fr,it,pt,pt-BR,ro}; do
  install -Dm644 "$work/build/espeak-ng-data/$file" "$out/$file"
done
du -sh "$out"
