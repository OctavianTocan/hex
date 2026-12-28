#!/usr/bin/env bash
# Publish the exact same versioned notes that the installed app can read offline.
source "$(dirname "$0")/env.sh"
{ read -r code; read -r name; } < "$out/version"
[ "$code" = "$(( $(g log -1 --format=%ct) / 60 ))" ] || stop "Build the last commit first."
python3 -I - "$root" "$out/app-own.apk" "$code" "$name" > "$out/latest.json.part" <<'P'
import hashlib, json, pathlib, subprocess, sys, zipfile
root, apk, code, name = sys.argv[1], pathlib.Path(sys.argv[2]), int(sys.argv[3]), sys.argv[4]
with zipfile.ZipFile(apk) as package:
    releases = json.loads(package.read('assets/h4x-changelog.json'))['releases']
if (releases[0]['versionCode'], releases[0]['versionName']) != (code, name):
    raise ValueError('The changelog belongs to a different build')
revision = subprocess.check_output(['git', '-C', root, 'rev-parse', 'HEAD'], text=True).strip()
news = [{'code': r['versionCode'], 'name': r['versionName'], 'notes': r['notes']} for r in releases]
# Older phones count unseen notes by commit time. Keep their unversioned
# entries until the normal 20-entry window has moved past them.
previous = pathlib.Path(root) / 'android/app/build/previous-release.json'
if previous.exists() and len(news) < 20:
    cutoff = news[-1]['code']
    legacy = json.loads(previous.read_text()).get('news', [])
    news.extend(n for n in legacy if 'name' not in n and n['code'] < cutoff)
print(json.dumps({'versionCode': code, 'versionName': name, 'minSdk': 31, 'file': f'hex-{code}.apk', 'size': apk.stat().st_size,
                  'sha256': hashlib.sha256(apk.read_bytes()).hexdigest(), 'revision': revision, 'news': news[:20]}, ensure_ascii=False))
P
# Keep the manifest within the installed updater's response size limit.
[ "$(wc -c < "$out/latest.json.part")" -le 100000 ] || stop "The update manifest is too large."
tailscale ssh "$server" "mkdir -p $folder"
tailscale ssh "$server" "cat > $folder/hex-$code.apk.part && mv $folder/hex-$code.apk.part $folder/hex-$code.apk" < "$out/app-own.apk"
# Android compiles the code this names while it installs (Updates.kt).
tailscale ssh "$server" "cat > $folder/hex-$code.dm" < "$out/baselineProfiles/0/app-own.dm"
# The link for a first installation always leads to the newest one.
tailscale ssh "$server" "cd $folder && cat > latest.json.part && ln -sf hex-$code.apk hex.apk && mv latest.json.part latest.json && ls -t hex-*.apk | tail -n +4 | xargs -r rm -- && ls -t hex-*.dm | tail -n +4 | xargs -r rm --" < "$out/latest.json.part"
want=$(sed -n 's/.*"sha256": "\([0-9a-f]*\)".*/\1/p' "$out/latest.json.part")
got=$(curl -fsS "${address}hex.apk" | sha256sum | cut -d' ' -f1)
[ "$want" = "$got" ] || stop "What the server gives out isn't what was built."
mv "$out/latest.json.part" "$out/latest.json"
say "Published $name: ${address}hex.apk"
