#!/usr/bin/env python3
"""Private Android own release receipt: bind a reviewed QA source/evidence to exact merged source and signed artifact.

This records the named evidence and its limits; it is not proof that arbitrary code is correct. The receipt is kept
on the authorized signer under android/app/build, never in the published feed or APK. No credentials are read.
"""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[3]
ROOTS = ('AGENTS.md', 'android/AGENTS.md', 'android/CONTRACTS', 'android/app/build.gradle.kts', 'scripts/own/verify',
         'scripts/own/settings-reference.py', 'scripts/own/build.sh', 'scripts/own/publish.sh', 'scripts/own/env.sh',
         'skills/h4x-settings/references/settings.md', 'scripts/own/release-notes.md')
PREFIX = 'scripts/own/verify/evidence/'


def git(*args):
    return subprocess.check_output(['git', '-C', str(ROOT), *args], text=True).strip()


def digest(path):
    h = hashlib.sha256()
    with path.open('rb') as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b''): h.update(chunk)
    return h.hexdigest()


def atomic_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    pending = path.with_suffix(path.suffix + '.part')
    pending.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n')
    pending.chmod(0o600)
    pending.replace(path)


def resolve(value):
    return git('rev-parse', '--verify', '--end-of-options', value + '^{commit}')


def prepare(candidate, evidence):
    head = resolve('HEAD'); candidate = resolve(candidate)
    if subprocess.run(['git', '-C', str(ROOT), 'merge-base', '--is-ancestor', candidate, head]).returncode:
        raise ValueError('QA source is not an ancestor of the exact own release.')
    if git('status', '--porcelain', '--untracked-files=no'):
        raise ValueError('Tracked files are not clean; compile and review the exact release source.')
    changed = git('diff', '--name-only', candidate, head).splitlines()
    if any(not p.startswith(PREFIX) or not p.endswith('.md') for p in changed):
        raise ValueError('Release changes after QA include more than evidence; check the new source instead.')
    evidence = evidence.resolve().relative_to(ROOT).as_posix()
    if not evidence.startswith(PREFIX) or not evidence.endswith('.md') or not (ROOT / evidence).is_file():
        raise ValueError('Evidence must be a tracked, scoped own verification Markdown file.')
    git('ls-files', '--error-unmatch', evidence)
    text = (ROOT / evidence).read_text()
    if candidate not in text or not all(heading in text for heading in ('## Exact candidate', '## Production checks')):
        raise ValueError('Evidence must state the exact QA source and production-check scope, with concrete results and limits.')
    files = sorted(git('ls-files', '--', *ROOTS).splitlines())
    if not files or 'android/CONTRACTS' not in files: raise ValueError('Missing governing evidence roots.')
    roots = {f: digest(ROOT / f) for f in files}
    return {'version': 1, 'source': head, 'sourceTree': git('rev-parse', 'HEAD^{tree}'),
            'qaSource': candidate, 'qaTree': git('rev-parse', candidate + '^{tree}'), 'evidence': evidence,
            'evidenceSha256': digest(ROOT / evidence), 'governingFiles': roots, 'scope': 'downstream Android own',
            'limit': 'Named source/compiled/real-device evidence in the checked-in report; not universal verification.'}


def validate_prepared(path):
    p = json.loads(path.read_text())
    if p.get('version') != 1 or p != prepare(p['qaSource'], ROOT / p['evidence']):
        raise ValueError('Prepared verification receipt is stale. Review exact source and prepare it again.')
    return p


def signed_version(path, apk, min_sdk, package_name):
    code, name, revision = path.read_text().splitlines()
    if revision != resolve('HEAD') or int(code) != int(git('show', '-s', '--format=%ct', revision)) // 60:
        raise ValueError('Signed version/source pairing is inconsistent.')
    if package_name != 'com.octaviantocan.hex' or not (29 <= min_sdk <= 36):
        raise ValueError('Unexpected own application identity or minimum SDK.')
    with zipfile.ZipFile(apk) as z:
        current = json.loads(z.read('assets/h4x-changelog.json'))['releases'][0]
    if current['versionCode'] != int(code) or current['versionName'] != name:
        raise ValueError('APK embedded changelog belongs to a different build.')
    return {'package': package_name, 'flavor': 'own', 'signed': True, 'build': int(code), 'name': name,
            'revision': revision, 'minSdk': min_sdk, 'bytes': apk.stat().st_size, 'sha256': digest(apk)}


def main():
    p = argparse.ArgumentParser(description=__doc__); sub = p.add_subparsers(dest='command', required=True)
    prep = sub.add_parser('prepare'); prep.add_argument('--candidate', required=True); prep.add_argument('--evidence', required=True, type=Path); prep.add_argument('--out', required=True,type=Path)
    verify = sub.add_parser('check-source'); verify.add_argument('--prepared', required=True,type=Path)
    for name in ('attest', 'check-artifact'):
        c = sub.add_parser(name); c.add_argument('--prepared', required=True,type=Path); c.add_argument('--receipt', required=True,type=Path); c.add_argument('--apk', required=True,type=Path); c.add_argument('--version-file', required=True,type=Path); c.add_argument('--min-sdk', required=True,type=int); c.add_argument('--package', required=True)
        if name == 'attest': c.add_argument('--changelog', required=True, choices=['true','false']); c.add_argument('--ears', required=True,choices=['true','false'])
    a = p.parse_args()
    if a.command == 'prepare':
        atomic_json(a.out, prepare(a.candidate, a.evidence)); print('Prepared private verification for exact own release source.'); return
    prepared = validate_prepared(a.prepared)
    if a.command == 'check-source': print('Exact own verification source/contract/evidence roots match.'); return
    signed = signed_version(a.version_file, a.apk, a.min_sdk, a.package)
    if a.command == 'attest':
        if a.changelog != 'true': raise ValueError('Own release requires its verified embedded changelog.')
        atomic_json(a.receipt, {'sourceProof': prepared, 'artifact': signed, 'flags': {'ownChangelog': a.changelog, 'ownEars': a.ears}})
        print('Private own verification receipt bound to exact signed APK.'); return
    prior = json.loads(a.receipt.read_text())
    if prior.get('sourceProof') != prepared or prior.get('artifact') != signed or prior.get('flags', {}).get('ownChangelog') != 'true' or prior.get('flags', {}).get('ownEars') not in ('true','false'):
        raise ValueError('Signed candidate/receipt mismatch; rebuild and verify exact own APK before publishing.')
    print('Exact signed own APK and private verification receipt match.')

if __name__ == '__main__':
    try: main()
    except (ValueError, KeyError, OSError, subprocess.SubprocessError, zipfile.BadZipFile) as exc:
        sys.exit(f'Own release verification refused: {exc}')
