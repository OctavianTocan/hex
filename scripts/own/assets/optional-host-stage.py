#!/usr/bin/env python3
"""Exact approved v3 asset staging, external Seagate only. No deployment.
Run `stream` on source and pipe directly to `receive` on mini via existing SSH;
use the exact receiver file as python3 -c argument (no receiver root-disk copy).
The receiver verifies old v1/v2 and all v3 bytes before an atomic no-clobber
rename. An interrupted attempt keeps only its own private external stage.
"""
import argparse
import base64
import ctypes
import hashlib
import io
import json
import os
from pathlib import Path
import re
import sys
import tarfile
import time

LEDGER_SHA = 'd9e2cb95f955201298c794d26121c719087ea15a63cfc132192e81300b7661ca'
MANIFEST_SHA = 'a4cb422b403ddba2b90723b00dc327492bd7460ab56ceef580eeb0a786ed3664'
OLD_ROUTES = '4bcaf2ab78f957b4fb7ff24ca6706553e13389b70f6036679f87d5cb79a81bed'
OLD_INDEX = 'f3c2d4feedb5fb82ebeae366f8f453af731f863ac28d6bf368060cd2bdcc80cc'
EXTERNAL = Path('/run/media/octaviantocan/Seagate Portable Drive')
TARGET = EXTERNAL / 'h4x-tonette-static-20270101'
STAGE = '.v3-stage-ed9ee4c26062'
RECEIPT = 'optional-v3-stage-ed9ee4c26062.json'
LEDGER_MEMBER = 'ledger.json'
V3_BYTES = 230_405_022
RATE = 2 * 1024 * 1024
CHUNK_LIMIT = 20 * 1024 * 1024


def require(condition, detail):
    if not condition:
        raise ValueError(detail)


def sha(data):
    return hashlib.sha256(data).hexdigest()


def cfhash(data, path):
    return sha(base64.b64encode(data) + Path(path).suffix[1:].encode('ascii'))[:32]


def encoded(data):
    return (json.dumps(data, sort_keys=True, separators=(',', ':'), ensure_ascii=False) + '\n').encode()


def verify_bytes(data, row):
    require(len(data) == row['bytes'] and sha(data) == row['sha256'] and
            cfhash(data, row['path']) == row['cfhash'], 'byte identity: ' + row['path'])


def parse_ledger(raw):
    require(sha(raw) == LEDGER_SHA and len(raw) == 149_500, 'ledger identity')
    data = json.loads(raw)
    require(data['schema'] == 1 and data['proposedPrefix'] == '/v3/data/', 'ledger schema')
    require(len(data['files']) == 204 and len(data['objects']) == 206 and
            len(data['licenses']) == 19, 'ledger counts')
    rows = data['objects'] + data['licenses'] + [data['manifest']]
    result = {}
    for row in rows:
        path = row['path']
        require(re.fullmatch(r'/v3/data/(?:chunks/[0-9a-f]{64}\.bin|licenses/[a-zA-Z0-9_.-]+|manifest\.json)', path), 'path')
        require(path not in result and 0 < row['bytes'] <= CHUNK_LIMIT and
                re.fullmatch('[0-9a-f]{64}', row['sha256']) and
                re.fullmatch('[0-9a-f]{32}', row['cfhash']), 'row identity')
        result[path] = row
    require(len(result) == 226 and sum(r['bytes'] for r in rows) == V3_BYTES and
            data['manifest']['sha256'] == MANIFEST_SHA, 'approved route byte/count identity')
    parts = {}
    for row in data['files']:
        offset = 0
        for chunk in row['chunks']:
            item = result[chunk['path']]
            require(chunk['offset'] == offset and chunk['bytes'] == item['bytes'] and
                    chunk['sha256'] == item['sha256'] and
                    chunk['path'] == '/v3/data/chunks/' + chunk['sha256'] + '.bin', 'chunk identity')
            parts.setdefault(chunk['path'], (row['source'], offset))
            offset += chunk['bytes']
        require(offset == row['bytes'], 'original size')
    require(set(parts) == {r['path'] for r in data['objects']}, 'complete original mapping')
    return data, result, parts


class RateLimited:
    def __init__(self, stream, rate):
        self.stream, self.rate, self.next_write = stream, rate, time.monotonic()

    def write(self, data):
        # No catch-up burst after remote preflight/backpressure. tar writes
        # bounded records; every record gets its own paced time slot.
        self.next_write = max(self.next_write, time.monotonic()) + len(data) / self.rate
        delay = self.next_write - time.monotonic()
        if delay > 0:
            time.sleep(delay)
        return self.stream.write(data)

    def flush(self):
        self.stream.flush()


def source_file(root, relative):
    p = root / relative
    require(not p.is_symlink() and p.is_file() and p.resolve().is_relative_to(root), 'source path identity')
    return p


def stream():
    root = Path(__file__).resolve().parents[3]
    source = root / 'scripts/own/assets'
    raw = (source / 'optional-host-ledger.json').read_bytes()
    ledger, rows, parts = parse_ledger(raw)
    out = RateLimited(sys.stdout.buffer, RATE)
    with tarfile.open(fileobj=out, mode='w|', format=tarfile.USTAR_FORMAT) as tar:
        def add(name, data):
            item = tarfile.TarInfo(name)
            item.size, item.mode, item.mtime = len(data), 0o600, 0
            tar.addfile(item, io.BytesIO(data))
        add(LEDGER_MEMBER, raw)
        for path, row in sorted(rows.items()):
            if path in parts:
                relative, offset = parts[path]
                with source_file(root, relative).open('rb') as f:
                    f.seek(offset)
                    data = f.read(row['bytes'])
            elif path == ledger['manifest']['path']:
                data = (source / 'optional-host-manifest.json').read_bytes()
            else:
                data = source_file(root, row['source']).read_bytes()
            verify_bytes(data, row)
            add(path[1:], data)
    out.flush()


def pressure(initial=False):
    full = next(s for s in Path('/proc/pressure/io').read_text().splitlines() if s.startswith('full '))
    rates = {k: float(v) for k, v in re.findall(r'(avg10|avg60)=([0-9.]+)', full)}
    limits = (5, 8) if initial else (8, 12)
    require(rates['avg10'] < limits[0] and rates['avg60'] < limits[1], f'unsafe full I/O pressure {rates}; hold')
    return rates


def directory(p, device):
    require(p.is_dir() and not p.is_symlink() and p.stat().st_dev == device, 'directory scope: ' + str(p))


def preflight(create=False):
    rates = pressure(initial=True)
    require(EXTERNAL.is_mount() and not EXTERNAL.is_symlink(), 'external mounted path')
    device = EXTERNAL.stat().st_dev
    require(device != Path('/').stat().st_dev, 'external must not be root device')
    for path in (TARGET, TARGET / 'assets', TARGET / 'evidence'):
        directory(path, device)
    st = os.statvfs(EXTERNAL)
    require(st.f_bavail * st.f_frsize >= 2 * 1024**3, 'external reserve')
    require(not (st.f_flag & getattr(os, 'ST_RDONLY', 1)), 'external read-only')
    if create:
        for p in (TARGET / STAGE, TARGET / 'assets/v3', TARGET / 'evidence' / RECEIPT):
            require(not os.path.lexists(p), 'existing destination; do not overwrite ' + str(p))
    return device, rates


class Pacer:
    def __init__(self, rate):
        self.rate = rate
        self.next = time.monotonic()
        self.count = 0

    def tick(self):
        # Portable Seagate may be rotational. Avoid a 4,576-file metadata or
        # random-seek burst even when the previous PSI sample was quiet.
        self.next = max(self.next, time.monotonic()) + 1 / self.rate
        time.sleep(max(0, self.next - time.monotonic()))
        self.count += 1
        if self.count % 16 == 0:
            pressure()


def files_under(base, rate):
    pace = Pacer(rate)
    def walk(directory):
        with os.scandir(directory) as entries:
            for entry in entries:
                pace.tick()
                require(not entry.is_symlink(), 'unexpected symlink')
                path = Path(entry.path)
                if entry.is_dir(follow_symlinks=False):
                    yield from walk(path)
                elif entry.is_file(follow_symlinks=False):
                    yield '/' + path.relative_to(base).as_posix(), path
                else:
                    raise ValueError('unexpected filesystem identity')
    yield from walk(base)


def exact_files(base):
    return {name for name, _ in files_under(base, 64)}


def verify_old():
    raw = (TARGET / 'evidence/cloudflare-manifest.json').read_bytes()
    index_raw = (TARGET / 'evidence/source-index.json').read_bytes()
    require(sha(raw) == OLD_ROUTES and sha(index_raw) == OLD_INDEX, 'prior exact evidence')
    routes, index = json.loads(raw)['manifest'], json.loads(index_raw)
    require(len(routes) == 4576 and len(index) == 4571, 'old catalog count')
    seen = set()
    # One paced traversal/hash (16 files per second); no burst metadata walk
    # followed by a second burst of small random data reads.
    for path, p in files_under(TARGET / 'assets', 16):
        require(path in routes and path not in seen, 'unexpected old path')
        row = routes[path]
        d = p.read_bytes()
        entry = index[row['hash']]
        require(len(d) == row['size'] == entry['size'] and sha(d) == entry['sha256'] and
                cfhash(d, path) == row['hash'], 'old asset changed: ' + path)
        seen.add(path)
    require(seen == set(routes), 'old path set')
    return routes


def rename_noreplace(src, dst):
    # Linux renameat2(RENAME_NOREPLACE) fails atomically if destination exists;
    # never fall back to an overwrite-capable operation.
    rename = ctypes.CDLL(None, use_errno=True).renameat2
    rename.argtypes = [ctypes.c_int, ctypes.c_char_p, ctypes.c_int, ctypes.c_char_p, ctypes.c_uint]
    rename.restype = ctypes.c_int
    if rename(-100, os.fsencode(src), -100, os.fsencode(dst), 1):
        raise OSError(ctypes.get_errno(), 'atomic no-replace rename')


def receive():
    device, before = preflight(create=True)
    prior = verify_old()
    pressure(initial=True)
    stage = TARGET / STAGE
    stage.mkdir(mode=0o700, exist_ok=False)
    directory(stage, device)
    with tarfile.open(fileobj=sys.stdin.buffer, mode='r|', format=tarfile.USTAR_FORMAT) as tar:
        member = tar.next()
        require(member is not None and member.name == LEDGER_MEMBER and member.type == tarfile.REGTYPE and
                member.size == 149_500, 'exact first member')
        raw = tar.extractfile(member).read()
        ledger, rows, _ = parse_ledger(raw)
        seen = set()
        while (member := tar.next()) is not None:
            pressure()
            path = '/' + member.name
            require(path in rows and path not in seen and member.type == tarfile.REGTYPE and
                    member.size == rows[path]['bytes'], 'unexpected or duplicate archive member')
            data = tar.extractfile(member).read()
            verify_bytes(data, rows[path])
            # A 20 MiB member may take ten seconds or longer to arrive.
            # Recheck after receiving it, before any external write.
            pressure()
            p = stage / member.name
            p.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
            directory(p.parent, device)
            with p.open('xb') as f:
                f.write(data)
                f.flush()
                os.fsync(f.fileno())
            pressure()
            seen.add(path)
        require(seen == set(rows), 'incomplete archive')
    require(exact_files(stage) == set(rows), 'staged path set')
    # Independent byte readback; original receiver buffers are no longer used.
    for path, row in sorted(rows.items()):
        pressure()
        verify_bytes((stage / path[1:]).read_bytes(), row)
    # Old path set remained untouched; all old bytes verified independently above.
    require(exact_files(TARGET / 'assets') == set(prior), 'old path set changed during transfer')
    _, final = preflight()
    # Verify the exact no-clobber target while old tree remains unchanged.
    rename_noreplace(stage / 'v3', TARGET / 'assets/v3')
    require(exact_files(TARGET / 'assets') == set(prior) | set(rows), 'combined path set')
    combined = dict(prior)
    combined.update({path: {'hash': row['cfhash'], 'size': row['bytes']} for path, row in rows.items()})
    require(len(combined) == 4802, 'combined count')
    receipt_dir = TARGET / 'evidence'
    result = {'schema': 1, 'ledgerSha256': sha(raw), 'manifestSha256': MANIFEST_SHA,
              'priorCloudflareManifestSha256': OLD_ROUTES, 'priorSourceIndexSha256': OLD_INDEX,
              'verifiedOldPaths': len(prior), 'verifiedNewPaths': len(rows), 'newBytes': V3_BYTES,
              'combinedPaths': len(combined), 'combinedCloudflareManifestSha256': sha(encoded({'manifest': combined})),
              'initialFullIO': before, 'finalFullIO': final, 'utc': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()),
              'state': 'external staging verified; not deployed'}
    # Private receipt outside public tree, no previous evidence modified.
    with (receipt_dir / RECEIPT).open('xb') as f:
        f.write(encoded(result))
        f.flush()
        os.fsync(f.fileno())
    stage.rmdir()  # only this exact empty staging directory; no recursive removal
    print(json.dumps(result, sort_keys=True))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=('stream', 'receive', 'preflight', 'ledger-check'))
    args = parser.parse_args()
    if args.action == 'stream':
        stream()
    elif args.action == 'receive':
        receive()
    elif args.action == 'preflight':
        _, rates = preflight(create=True)
        print(json.dumps({'external': str(TARGET), 'fullIO': rates, 'ready': True}))
    else:
        path = Path(__file__).resolve().with_name('optional-host-ledger.json')
        _, rows, parts = parse_ledger(path.read_bytes())
        print(f'Exact ledger: {len(parts)} chunks, {len(rows)} public paths, {sum(r["bytes"] for r in rows.values())} bytes; no transfer')


if __name__ == '__main__':
    main()
