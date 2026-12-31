#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); out=$1; java=${JAVA_HOME:+$JAVA_HOME/bin/}java
mkdir -p "$out/scene-stubs" "$out/scene-images"
"${java}c" --release 17 -d "$out/scene-stubs" $(find "$here/scene-stubs" -name '*.java')
"$java" -Djava.awt.headless=true -Xmx1g -cp "$out/scene-stubs:$(cat "$out/classpath")" ly.anoma.hex.verify.Scenes "$out/scene-images"
