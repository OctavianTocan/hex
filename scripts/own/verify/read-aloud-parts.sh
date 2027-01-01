#!/usr/bin/env bash
# Exact production text splitting functions; no audio, Android service or model invocation.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); root=$(cd "$here/../../.." && pwd)
baseline=${1:?baseline required}; out=${2:?fresh SSD-backed output required}
mkdir -p "$out/scratch"; out=$(cd "$out" && pwd)
[[ "$out" != /tmp && "$out" != /tmp/* ]]
test ! -e "$out/classes"
src=android/app/src/main/java/ly/anoma/hex/own/speech
parts(){ sed -n '/^    fun parts(text: String): List<String> {/,/^    }/p; /^    private companion object { const val BREATH = /p'; }
pieces(){ sed -n '/^        private const val PIECE = /p; /^        fun pieces(text: String): List<IntRange> {/,/^        }/p'; }
{ printf 'package ly.anoma.hex.own\nimport java.text.BreakIterator\ninternal class VoiceParts(val inOneGo:Boolean){\n'; parts < "$root/$src/Voices.kt"; printf '}\ninternal object ReadPieces {\n'; pieces < "$root/$src/ReadAloud.kt"; printf '}\n'; } > "$out/ReadParts.kt"
{ printf 'package ly.anoma.hex.own\nimport java.text.BreakIterator\ninternal class VoicePartsPrevious(val inOneGo:Boolean){\n'; git -C "$root" show "$baseline:$src/Voices.kt" | parts; printf '}\ninternal object ReadPiecesPrevious {\n'; git -C "$root" show "$baseline:$src/ReadAloud.kt" | pieces; printf '}\n'; } > "$out/ReadPartsPrevious.kt"
JAVA_OPTS="-Djava.io.tmpdir=$out/scratch" kotlinc -nowarn -jvm-target 17 -d "$out/classes" "$out/ReadParts.kt" "$out/ReadPartsPrevious.kt" "$here/read-aloud-parts/ReadPartsReplay.kt"
kotlin "-J-Djava.io.tmpdir=$out/scratch" -J-Xms128m -J-Xmx1g -classpath "$out/classes" ly.anoma.hex.own.ReadPartsReplayKt
