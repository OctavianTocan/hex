#!/usr/bin/env python3
"""Prepare immutable, licensed Tonette UI effect files from the exact existing bank.

No network, no host changes, no app build. Default is an explicitly selected
small slice. --all is an explicit generation request for the entire verified
catalog; it is not a request to deploy it. Never overwrite another asset tree.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[3]
ASSETS = ROOT / 'android/app/src/main/assets'
BANK_SHA = 'cc77eba32e7a1a7b9f30a5032df6c5f980e6702c1833a7b2399c470f92c4bbb0'
BANK_SIZE = 37148544


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--output', type=Path, required=True)
    which = p.add_mutually_exclusive_group(required=True)
    which.add_argument('--effect', action='append', help='Exact existing group/item ID; repeat for a bounded test slice')
    which.add_argument('--all', action='store_true', help='Generate the whole existing MIT catalog (not deployment)')
    args = p.parse_args()
    if args.output.exists() or args.output.is_symlink():
        raise SystemExit('Choose a new task-owned output directory; nothing is overwritten.')
    rows = [line.split('\t') for line in (ASSETS / 'tonette.tsv').read_text().splitlines()]
    catalog = {path:(int(offset),int(length),int(ms),sha) for path,offset,length,ms,sha in rows}
    if len(catalog)!=len(rows) or len(catalog)!=4571: raise SystemExit('Unexpected catalog')
    ids = set(catalog) if args.all else set(args.effect)
    if not ids <= set(catalog): raise SystemExit('Unknown selected ID')
    if not args.all and len(ids)>20: raise SystemExit('Bounded slice limited to 20 explicit effects')
    digest = hashlib.sha256(); at = 0
    chosen = {}
    with (ASSETS / 'tonette.bin').open('rb') as bank:
        for path,(offset,length,ms,sha) in catalog.items():
            if not (re.fullmatch(r'[a-z0-9-]+/[a-z0-9-]+',path) and offset==at and 0<length<=36_096 and 0<ms<=5000 and re.fullmatch(r'[0-9a-f]{64}',sha)):
                raise SystemExit(f'Bad catalog entry: {path}')
            data = bank.read(length)
            if len(data)!=length or hashlib.sha256(data).hexdigest()!=sha: raise SystemExit(f'Bad bytes: {path}')
            at += length; digest.update(data)
            if path in ids: chosen[path] = (length,ms,sha)
        if bank.read(1) or at!=BANK_SIZE or digest.hexdigest()!=BANK_SHA: raise SystemExit('Unexpected bank identity')
    args.output.mkdir(parents=False,exist_ok=False)
    target = args.output / 'v1/tonette'; target.mkdir(parents=True,exist_ok=False)
    # Stream exactly the selected entries; duplicate bytes share their hash URL.
    written = set()
    with (ASSETS / 'tonette.bin').open('rb') as bank:
        for path, (length,ms,sha) in sorted(chosen.items()):
            if sha in written: continue
            bank.seek(catalog[path][0]); data=bank.read(length)
            if len(data)!=length or hashlib.sha256(data).hexdigest()!=sha: raise SystemExit('Bank changed after verification')
            dest=target / f'{sha}.mp3'
            with dest.open('xb') as f: f.write(data)
            if hashlib.sha256(dest.read_bytes()).hexdigest()!=sha: raise SystemExit('Readback failed')
            written.add(sha)
    license_bytes = (ASSETS / 'licenses/tonette.txt').read_bytes()
    (target/'LICENSE.txt').write_bytes(license_bytes)
    manifest={'format':1,'catalog':'tonette','bank_sha256':BANK_SHA,'license':'MIT','license_sha256':hashlib.sha256(license_bytes).hexdigest(),
              'complete':args.all,'items':[{'id':path,'bytes':n,'duration_ms':ms,'sha256':sha,'path':f'/v1/tonette/{sha}.mp3'} for path,(n,ms,sha) in sorted(chosen.items())]}
    (target/'manifest.json').write_text(json.dumps(manifest,ensure_ascii=False,separators=(',',':'))+'\n')
    print(f'{len(chosen)} effects, {len(written)} unique MP3 objects, {sum((target/f"{sha}.mp3").stat().st_size for sha in written)} sound bytes, MIT LICENSE + manifest; not deployed')


if __name__=='__main__': main()
