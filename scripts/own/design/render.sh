#!/usr/bin/env bash
# Local artwork rendering for design iteration. Not a test or release gate.
set -euo pipefail
if [ "$#" -lt 1 ] || [ "$#" -gt 2 ]; then
    printf 'Usage: %s NEW_OUTPUT_DIRECTORY [portraits|gallery|keyboard|burst|materials|shapes|viewports|matched|films|all]\n' "$0" >&2
    exit 2
fi
out=$1
mode=${2:-all}
case "$mode" in portraits|gallery|keyboard|burst|materials|shapes|viewports|matched|films|all) ;; *) echo "Unknown design mode: $mode" >&2; exit 2 ;; esac
if [ -e "$out" ] && [ -n "$(ls -A "$out" 2>/dev/null || true)" ]; then
    echo "Choose a new, empty design-output directory." >&2
    exit 2
fi
mkdir -p "$out/classes"
out=$(cd "$out" && pwd)
root=$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)
design="$root/scripts/own/design"
source_dir="$root/android/app/src/main/java/ly/anoma/hex/own/appearance"
if [ -n "${JAVA_HOME:-}" ]; then javac="$JAVA_HOME/bin/javac"; java="$JAVA_HOME/bin/java"; else javac=javac; java=java; fi
"$javac" -d "$out/classes" "$source_dir"/Buddy{Art,Math,Effects,Motion,Habitat,GalleryAwakenings,Contact}.java "$design"/*.java
render() { "$java" -Xmx384m -Djava.awt.headless=true -cp "$out/classes" "$@"; }
write() {
    local name=$1; shift
    if [[ "$mode" == "$name" || "$mode" == all ]]; then mkdir -p "$out/$name"; render "$@" "$out/$name"; fi
}
write portraits BuddyRender
write gallery BuddyGalleryFilm
write keyboard BuddyFilm
write materials BuddyMaterialFilm
write shapes BuddyShapeFilm
write viewports BuddyViewportFilm
if [[ "$mode" == burst || "$mode" == all ]]; then mkdir -p "$out/burst"; render BuddyFilm "$out/burst" burst; render BuddyFilm "$out/burst" delete; fi
if [[ "$mode" == matched || "$mode" == all ]]; then
    mkdir -p "$out/matched/cards" "$out/matched/onset" "$out/matched/keyboard"
    render BuddyGalleryMatchedFilm "$out/matched/cards"
    render BuddyGalleryMatchedFilm "$out/matched/onset" onset
    render BuddyMatchedFilm "$out/matched/keyboard"
fi
if [[ "$mode" == films || "$mode" == all ]]; then
    command -v ffmpeg >/dev/null || { echo 'FFmpeg is required for films.' >&2; exit 1; }
    mkdir -p "$out/films"
    render BuddyFilm stream | ffmpeg -hide_banner -loglevel error -f rawvideo -pix_fmt rgb24 -s 1248x710 -framerate 30 -i - -an -c:v libx264 -threads 2 -preset fast -crf 20 -pix_fmt yuv420p -movflags +faststart "$out/films/six-companions-silent.mp4"
    render BuddyStudioFilm | ffmpeg -hide_banner -loglevel error -f rawvideo -pix_fmt rgb24 -s 390x824 -framerate 30 -i - -an -c:v libx264 -threads 2 -preset fast -crf 19 -pix_fmt yuv420p -movflags +faststart "$out/films/studio-silent.mp4"
    render BuddyStudioFilm contact "$out/films"
fi
printf 'Rendered local companion design: %s\n' "$out"
