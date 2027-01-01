#!/usr/bin/env bash
# Publish the exact same versioned notes that the installed app can read offline.
source "$(dirname "$0")/env.sh"
{ read -r code; read -r name; read -r revision; } < "$out/version"
[ "$revision" = "$(g rev-parse HEAD)" ] || stop "Build the last commit first."
# This guard is only for the downstream own release, never debug/development builds.
prepared="$root/android/app/build/own-verification.json"
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -n1)
"$tools/apksigner" verify "$out/app-own.apk"
badging=$("$tools/aapt2" dump badging "$out/app-own.apk")
identity=$(python3 -I "$own/verify/apk_identity.py" <<< "$badging") || stop "Read the exact signed APK package and minimum SDK before release."
read -r package minimum <<< "$identity"
python3 -I "$own/verify/release_receipt.py" check-artifact --prepared "$prepared" --receipt "$out/release-verification.json" --apk "$out/app-own.apk" --version-file "$out/version" --package "$package" --min-sdk "$minimum" || stop "Rebuild the exact signed own APK with a current private QA receipt before publishing."

python3 -I - "$root" "$out/app-own.apk" "$code" "$name" "$revision" "$minimum" > "$out/latest.json.part" <<'P'
import hashlib, json, pathlib, sys, zipfile
root, apk, code, name, revision, minimum = sys.argv[1], pathlib.Path(sys.argv[2]), int(sys.argv[3]), sys.argv[4], sys.argv[5], int(sys.argv[6])
with zipfile.ZipFile(apk) as package:
    releases = json.loads(package.read('assets/h4x-changelog.json'))['releases']
if (releases[0]['versionCode'], releases[0]['versionName']) != (code, name):
    raise ValueError('The changelog belongs to a different build')
news = [{'code': r['versionCode'], 'name': r['versionName'], 'notes': r['notes']} for r in releases]
# Older phones count unseen notes by commit time. Keep their unversioned
# entries until the normal 20-entry window has moved past them.
previous = pathlib.Path(root) / 'android/app/build/previous-release.json'
if previous.exists() and len(news) < 20:
    cutoff = news[-1]['code']
    legacy = json.loads(previous.read_text()).get('news', [])
    news.extend(n for n in legacy if 'name' not in n and n['code'] < cutoff)
print(json.dumps({'versionCode': code, 'versionName': name, 'minSdk': minimum, 'file': f'hex-{code}.apk', 'size': apk.stat().st_size,
                  'sha256': hashlib.sha256(apk.read_bytes()).hexdigest(), 'revision': revision, 'news': news[:20]}, ensure_ascii=False))
P
# Keep the manifest within the installed updater's response size limit.
[ "$(wc -c < "$out/latest.json.part")" -le 100000 ] || stop "The update manifest is too large."
tailscale ssh "$server" "mkdir -p $folder"
tailscale ssh "$server" "cat > $folder/hex-$code.apk.part && mv $folder/hex-$code.apk.part $folder/hex-$code.apk" < "$out/app-own.apk"
# Android compiles the code this names while it installs (Updates.kt).
tailscale ssh "$server" "cat > $folder/hex-$code.dm" < "$out/baselineProfiles/0/app-own.dm"
# Checked before any phone is offered it.
want=$(sed -n 's/.*"sha256": "\([0-9a-f]*\)".*/\1/p' "$out/latest.json.part")
got=$(curl -fsS "${address}hex-$code.apk" | sha256sum | cut -d' ' -f1)
[ "$want" = "$got" ] || stop "What the server gives out isn't what was built."
# The link for a first installation always leads to the newest one.
tailscale ssh "$server" "cd $folder && cat > latest.json.part && ln -sf hex-$code.apk hex.apk && mv latest.json.part latest.json && ls -t hex-*.apk | grep -E '^hex-[0-9]+\.apk$' | tail -n +4 | xargs -r rm -- && ls -t hex-*.dm | tail -n +4 | xargs -r rm --" < "$out/latest.json.part"
mv "$out/latest.json.part" "$out/latest.json"
say "Published $name: ${address}hex.apk"
