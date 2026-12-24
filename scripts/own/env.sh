# Sourced by the others: where things are.
set -euo pipefail
own=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
root=$(cd "$own/../.." && pwd)
key=$HOME/.config/hex-own/signing
out=$root/android/app/build/outputs/apk/own
export ANDROID_HOME=${ANDROID_HOME:-$HOME/Android/Sdk}
if [ -z "${HEX_JAVA:-}" ]; then HEX_JAVA=$(ls -d "$HOME"/.local/share/mise/installs/java/temurin-21* | tail -n1); fi
export JAVA_HOME=$HEX_JAVA
g() { git -C "$root" "$@"; }
say() { printf '\n%s\n' "$*"; }
stop() { printf '%s\n' "$*" >&2; exit 1; }
# server, folder and address: where phones get new versions. Kept out of the repository.
[ -f "$HOME/.config/hex-own/server.env" ] || { echo "Missing: ~/.config/hex-own/server.env with server, folder and address." >&2; exit 1; }
source "$HOME/.config/hex-own/server.env"
