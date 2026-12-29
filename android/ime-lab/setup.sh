#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
: "${LAB:?Set LAB to a new private SSD directory}"
[[ "$LAB" == "$HOME/"* && "$LAB" != "$HOME/" && "$LAB" != *..* ]] || exit 2
umask 077
mkdir -p "$LAB/runner" "$LAB/td"
export TMPDIR="$LAB" npm_config_cache="$LAB/npm-cache" E2E_TELEMETRY_DISABLED=1 DO_NOT_TRACK=1
cp package*.json *.ts speech-input.py "$LAB/runner/"
npm ci --prefix "$LAB/runner" --ignore-scripts --no-audit --no-fund
bash editor.sh
cd "$LAB"
archive=tinydroid-v0.11.4-linux-x86_64.tar.xz
curl -fsSL "https://github.com/zhinea/tinydroid/releases/download/v0.11.4/$archive" -o "$archive"
echo "728fbaa6ff1b8fdf5a82bddf26ec57c9b6358e8214aa1d19075c7893212dd1b7  $archive" | sha256sum -c -
tar -xJf "$archive" -C td
