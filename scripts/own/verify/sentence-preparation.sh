#!/usr/bin/env bash
# Exact previous Sentence Kotlin methods, actual candidate, existing compiled
# app support and public shipped English SentenceNet. No network or device.
set -euo pipefail
here=$(cd "$(dirname "$0")"&&pwd);root=$(cd "$here/../../.."&&pwd)
base=${1:?baseline revision};out=${2:?fresh SSD output};java=${3:?Java binary};compiler=${4:?pinned compiler classpath};cp=${5:?actual app classpath};friend=${6:?actual Kotlin app jar}
[[ "$out" == /* && "$out" != /tmp && "$out" != /tmp/* && ! -e "$out" ]]
umask 077;mkdir -m700 "$out" "$out/scratch" "$out/classes"
a=android/app/src/main/java/ly/anoma/hex/own/prediction/Sentence.kt
git -C "$root" show "$base:$a" > "$out/PreviousSentence.kt"
python3 - "$out/PreviousSentence.kt" "$out/PreviousHelpers.kt" <<'PY'
import sys,pathlib,re,textwrap
src,dest=map(pathlib.Path,sys.argv[1:]);s=src.read_text()
a=s.index("    private inline fun best(");b=s.index("\n\n    /**",a)
top=textwrap.dedent(s[a:b]).replace("private inline fun best(","internal inline fun previousBest(",1)
assert "best.indexOfFirst" in top and "if (best.size > most) best.removeAt(most)" in top
a=s.index("    private fun quick(");b=s.index("        val byWord",a)
ids=textwrap.dedent(s[a:b]).replace("private fun quick(net: SentenceNet, text: String): FloatArray? {","internal fun previousIds(text:String,numbers:Map<String,Int>):IntArray? {",1)
old="    val chances = net.next(IntArray(said.size) { numbers[said[it]] ?: numbers[said[it].lowercase()] ?: -1 })"
assert old in ids;ids=ids.replace(old,"    return IntArray(said.size) { numbers[said[it]] ?: numbers[said[it].lowercase()] ?: -1 }",1)
pattern=next(l.strip() for l in s.splitlines() if 'private val WORD = Regex(' in l)
assert "WORD.findAll" in ids and "net.next" not in ids
dest.write_text("package ly.anoma.hex.own\n\n"+pattern+"\n\n"+top+"\n\n"+ids+"}\n")
PY
"$java" -Xmx1g -Djava.io.tmpdir="$out/scratch" -cp "$compiler" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
    -no-stdlib -no-reflect -jvm-target 17 -Xfriend-paths="$friend" -classpath "$cp" -d "$out/classes" \
    "$out/PreviousHelpers.kt" "$root/android/app/src/main/java/ly/anoma/hex/own/prediction/SentencePreparation.kt" "$here/sentence-preparation/Replay.kt" > "$out/compile.log" 2>&1
"$java" -Xms128m -Xmx1g -XX:+UseSerialGC -XX:ActiveProcessorCount=2 -Djava.io.tmpdir="$out/scratch" -cp "$out/classes:$cp" \
    ly.anoma.hex.own.ReplayKt "$root/android/app/src/main/assets"
