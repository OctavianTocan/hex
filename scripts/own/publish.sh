#!/usr/bin/env bash
# Offers the built app to the phones. "- " lines in the bodies of our commits to android/ are what is new; each counts from the day it
# was written, as an update gives all commits a new date.
source "$(dirname "$0")/env.sh"
{ read -r code; read -r name; } < "$out/version"
[ "$code" = "$(( $(g log -1 --format=%ct) / 60 ))" ] || stop "Build the last commit first."
python3 -I - "$root" "$out/app-own.apk" "$code" "$name" > "$out/latest.json" <<'P'
import hashlib, json, pathlib, subprocess, sys
root, apk, code, name = sys.argv[1], pathlib.Path(sys.argv[2]), int(sys.argv[3]), sys.argv[4]
log = subprocess.run(['git', '-C', root, 'log', 'origin/HEAD..HEAD', '--format=%at%x00%b%x01', '--', 'android'], capture_output=True, text=True, check=True).stdout
news = []
for part in filter(str.strip, log.split('\x01')):
    at, body = part.strip().split('\x00')
    notes = [line[2:].strip() for line in body.splitlines() if line.startswith('- ')]
    if notes: news.append({'code': int(at) // 60, 'notes': notes})
print(json.dumps({'versionCode': code, 'versionName': name, 'minSdk': 31, 'file': f'hex-{code}.apk', 'size': apk.stat().st_size,
                  'sha256': hashlib.sha256(apk.read_bytes()).hexdigest(), 'news': news[:20]}, ensure_ascii=False))
P
tailscale ssh "$server" "mkdir -p $folder"
tailscale ssh "$server" "cat > $folder/hex-$code.apk.part && mv $folder/hex-$code.apk.part $folder/hex-$code.apk" < "$out/app-own.apk"
# Android compiles the code this names while it installs (Updates.kt).
tailscale ssh "$server" "cat > $folder/hex-$code.dm" < "$out/baselineProfiles/0/app-own.dm"
# The link for a first installation always leads to the newest one.
tailscale ssh "$server" "cd $folder && cat > latest.json.part && ln -sf hex-$code.apk hex.apk && mv latest.json.part latest.json && ls -t hex-*.apk | tail -n +4 | xargs -r rm -- && ls -t hex-*.dm | tail -n +4 | xargs -r rm --" < "$out/latest.json"
want=$(sed -n 's/.*"sha256": "\([0-9a-f]*\)".*/\1/p' "$out/latest.json")
got=$(curl -fsS "${address}hex.apk" | sha256sum | cut -d' ' -f1)
[ "$want" = "$got" ] || stop "What the server gives out isn't what was built."
say "Published $name: ${address}hex.apk"
