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
import stat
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
OLD_JOURNAL = 'optional-v3-old-readback-ed9ee4c26062'
LEDGER_MEMBER = 'ledger.json'
V3_BYTES = 230_405_022
RATE = 2 * 1024 * 1024
CHUNK_LIMIT = 20 * 1024 * 1024
# Consecutive host-pressure pauses only make our own read cadence slower.
# Never compensate or hurry to catch up after a pause.
PACE_FACTOR = 1.0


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


def pause_guard():
    global PACE_FACTOR
    try:
        return pressure()
    except ValueError as spike:
        # Stop all external reads/writes. Only sample /proc while the
        # shared host settles. Never resume on a single transient low sample.
        PACE_FACTOR = max(0.125, PACE_FACTOR * 0.5)
        print(f'Pausing protected external I/O: {spike}; read pacing factor now {PACE_FACTOR}', file=sys.stderr, flush=True)
        until = time.monotonic() + 180
        quiet = 0
        while time.monotonic() < until:
            time.sleep(10)
            try:
                sample = pressure(initial=True)
                quiet += 1
                if quiet == 3:
                    print(f'Resuming protected external I/O: {sample}', file=sys.stderr, flush=True)
                    return sample
            except ValueError:
                quiet = 0
        raise ValueError('No sustained quiet after 180s; hold exact verified evidence')


class Pacer:
    def __init__(self, rate):
        self.rate = rate
        self.next = time.monotonic()
        self.count = 0

    def tick(self, rate=None):
        # Never catch up with a burst after pause or SSH backpressure.
        self.next = max(self.next, time.monotonic()) + 1 / ((rate or self.rate) * PACE_FACTOR)
        time.sleep(max(0, self.next - time.monotonic()))
        self.count += 1
        if self.count % 16 == 0:
            pause_guard()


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
    return {name for name, _ in files_under(base, 32)}


def file_identity(path, device):
    info = path.lstat()
    require(stat.S_ISREG(info.st_mode) and info.st_dev == device, 'external regular asset required')
    # ctime is additionally recorded because restoring a file mtime must not
    # make a changed old asset look like a prior verified byte identity.
    return [info.st_dev, info.st_ino, info.st_size, info.st_mtime_ns, info.st_ctime_ns, info.st_mode]


class OldReceipt:
    """Private append-only, atomic recovery journal on the external volume.
    Each row independently verified exact bytes on this host. A restart can
    reuse a row ONLY if current device/inode/size/time/mode still matches.
    A changed identity always receives a fresh full SHA and CF hash check.
    """
    def __init__(self, routes, index, device):
        self.routes, self.index, self.device = routes, index, device
        self.folder = TARGET / 'evidence' / OLD_JOURNAL
        self.rows, self.pending, self.sequence, self.previous = {}, [], 0, '0' * 64
        pause_guard()
        if not os.path.lexists(self.folder):
            self.folder.mkdir(mode=0o700, exist_ok=False)
        directory(self.folder, device)
        require(stat.S_IMODE(self.folder.stat().st_mode) & 0o077 == 0, 'journal must be private')
        names = sorted(p.name for p in self.folder.iterdir())
        pending_file = None
        for name in names:
            if re.fullmatch(r'\.pending-[0-9]{6}\.json', name):
                require(pending_file is None, 'multiple pending evidence batches')
                pending_file = self.folder / name
                continue
            require(name == f'batch-{self.sequence:06d}.json', 'journal sequence changed')
            p = self.folder / name
            pause_guard()
            self.private_file(p)
            raw = p.read_bytes()
            self.accept(raw)
        if pending_file is not None:
            require(pending_file.name == f'.pending-{self.sequence:06d}.json', 'unexpected pending journal sequence')
            pause_guard();self.private_file(pending_file,partial=True)
            raw = pending_file.read_bytes()
            try:
                self.decoded(raw)
            except (ValueError, KeyError, TypeError, UnicodeError):
                # Only this exact owner-private, unauthenticated partial batch
                # may be removed. Earlier committed evidence is untouched.
                pending_file.unlink()
            else:
                rename_noreplace(pending_file, self.folder / f'batch-{self.sequence:06d}.json')
                sync_directory(self.folder)
                self.accept(raw)

    def private_file(self, path, partial=False):
        info=path.lstat()
        require(stat.S_ISREG(info.st_mode) and info.st_dev==self.device and info.st_nlink==1 and
                info.st_uid==os.getuid() and stat.S_IMODE(info.st_mode)&0o077==0, 'private journal file identity')
        require((0 if partial else 1) <= info.st_size <= 100_000, 'bounded journal batch')

    def decoded(self, raw):
        body = json.loads(raw)
        require(raw==encoded(body), 'noncanonical journal batch')
        require(body['schema']==1 and body['routesSha256']==OLD_ROUTES and body['sourceIndexSha256']==OLD_INDEX and
                body['sequence']==self.sequence and body['previous']==self.previous, 'journal binding')
        rows = body['rows']
        require(isinstance(rows,list) and 0<len(rows)<=64 and len({r['path'] for r in rows})==len(rows), 'journal batch shape')
        for row in rows:
            route=self.routes[row['path']];entry=self.index[route['hash']]
            identity=row['identity']
            require(row['bytes']==route['size']==entry['size'] and row['sha256']==entry['sha256'] and
                    row['cfhash']==route['hash'] and len(identity)==6 and all(type(v) is int for v in identity) and
                    identity[2]==row['bytes'] and stat.S_ISREG(identity[5]) and type(row['verifiedAtNs']) is int and row['verifiedAtNs']>0, 'journal exact asset binding')
        return rows

    def accept(self, raw):
        rows=self.decoded(raw)
        for row in rows:self.rows[row['path']]=row
        self.previous=sha(raw);self.sequence+=1

    def remember(self, path, identity):
        route=self.routes[path];entry=self.index[route['hash']]
        row={'path':path,'identity':identity,'bytes':entry['size'],'sha256':entry['sha256'],'cfhash':route['hash'],'verifiedAtNs':time.time_ns()}
        self.pending.append(row)
        if len(self.pending)==64:self.flush()

    def flush(self):
        if not self.pending:return
        pause_guard()
        raw=encoded({'schema':1,'routesSha256':OLD_ROUTES,'sourceIndexSha256':OLD_INDEX,
                     'sequence':self.sequence,'previous':self.previous,'rows':self.pending})
        self.decoded(raw)
        tmp=self.folder/f'.pending-{self.sequence:06d}.json'
        fd=os.open(tmp,os.O_WRONLY|os.O_CREAT|os.O_EXCL|os.O_NOFOLLOW,0o600)
        with os.fdopen(fd,'wb') as f:
            f.write(raw);f.flush();os.fsync(f.fileno())
        self.private_file(tmp)
        pause_guard()
        rename_noreplace(tmp,self.folder/f'batch-{self.sequence:06d}.json')
        sync_directory(self.folder)
        self.accept(raw);self.pending=[]


def journal_check():
    """Independent read-only private receipt chain validation. No file stats
    for old assets are claimed here; the next actual stage rechecks them.
    """
    device, rates=preflight()
    raw=(TARGET/'evidence/cloudflare-manifest.json').read_bytes()
    index_raw=(TARGET/'evidence/source-index.json').read_bytes()
    require(sha(raw)==OLD_ROUTES and sha(index_raw)==OLD_INDEX,'prior evidence identity')
    receipt=object.__new__(OldReceipt)
    receipt.routes=json.loads(raw)['manifest'];receipt.index=json.loads(index_raw);receipt.device=device
    receipt.folder=TARGET/'evidence'/OLD_JOURNAL
    directory(receipt.folder,device)
    require(stat.S_IMODE(receipt.folder.stat().st_mode)&0o077==0,'private journal directory')
    receipt.rows={};receipt.pending=[];receipt.sequence=0;receipt.previous='0'*64
    for path in sorted(receipt.folder.iterdir()):
        pressure(initial=True)
        require(path.name==f'batch-{receipt.sequence:06d}.json','uncommitted or unknown evidence, leave untouched')
        receipt.private_file(path);receipt.accept(path.read_bytes())
    print(json.dumps({'oldVerifiedRecorded':len(receipt.rows),'oldTotalExpected':len(receipt.routes),
        'recordedBytes':sum(row['bytes'] for row in receipt.rows.values()),'journalBatches':receipt.sequence,
        'lastReceiptSha256':receipt.previous,'oldRoutesSha256':OLD_ROUTES,'oldIndexSha256':OLD_INDEX,
        'initialFullIO':rates,'finalFullIO':pressure(initial=True),'status':'private receipt chain verified; old file identities must be rechecked before promotion'},sort_keys=True))


def verify_old(device):
    pause_guard()
    raw = (TARGET / 'evidence/cloudflare-manifest.json').read_bytes()
    index_raw = (TARGET / 'evidence/source-index.json').read_bytes()
    require(sha(raw) == OLD_ROUTES and sha(index_raw) == OLD_INDEX, 'prior exact evidence')
    routes, index = json.loads(raw)['manifest'], json.loads(index_raw)
    require(len(routes) == 4576 and len(index) == 4571, 'old catalog count')
    for subdir in ('v1','v1/tonette','v2','v2/tonette'):
        directory(TARGET/'assets'/subdir,device)
    receipt=OldReceipt(routes,index,device)
    pace=Pacer(8);fresh=0;reused=0
    for path, row in sorted(routes.items()):
        prior=receipt.rows.get(path)
        pace.tick(32 if prior is not None else 8)
        p=TARGET/'assets'/path[1:]
        before=file_identity(p,device)
        if prior is not None and prior['identity']==before:
            reused+=1;continue
        pause_guard()
        d=p.read_bytes();after=file_identity(p,device);entry=index[row['hash']]
        require(before==after and len(d)==row['size']==entry['size'] and sha(d)==entry['sha256'] and
                cfhash(d,path)==row['hash'], 'old asset changed: '+path)
        receipt.remember(path,after);fresh+=1
    receipt.flush()
    require(receipt.rows.keys()==routes.keys(), 'old receipt coverage')
    # Final paced enumeration also rechecks metadata, not just filenames.
    # Any path that changed since the preceding pass gets a full fresh hash.
    seen=set()
    for path,p in files_under(TARGET/'assets',32):
        require(path in routes and path not in seen,'unexpected old asset')
        seen.add(path);prior=receipt.rows[path];before=file_identity(p,device)
        if prior['identity']==before:continue
        pause_guard();d=p.read_bytes();after=file_identity(p,device);row=routes[path];entry=index[row['hash']]
        require(before==after and len(d)==row['size']==entry['size'] and sha(d)==entry['sha256'] and
                cfhash(d,path)==row['hash'], 'old asset changed: '+path)
        receipt.remember(path,after);fresh+=1
    receipt.flush()
    require(seen==set(routes), 'old path set')
    # No previously checked byte identity is accepted after an ordinary file
    # replacement/edit. The final pass after staging repeats this guard.
    print(f'Old exact assets: {fresh} full byte checks, {reused} stable verified receipts; {receipt.sequence} committed batches',file=sys.stderr,flush=True)
    return routes, receipt


def sync_directory(path):
    fd=os.open(path,os.O_RDONLY|os.O_DIRECTORY|os.O_NOFOLLOW)
    try:os.fsync(fd)
    finally:os.close(fd)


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
    prior, old_receipt = verify_old(device)
    pause_guard()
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
            pause_guard()
            path = '/' + member.name
            require(path in rows and path not in seen and member.type == tarfile.REGTYPE and
                    member.size == rows[path]['bytes'], 'unexpected or duplicate archive member')
            data = tar.extractfile(member).read()
            verify_bytes(data, rows[path])
            # A 20 MiB member may take ten seconds or longer to arrive.
            # Recheck after receiving it, before any external write.
            pause_guard()
            p = stage / member.name
            p.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
            directory(p.parent, device)
            with p.open('xb') as f:
                f.write(data)
                f.flush()
                os.fsync(f.fileno())
            pause_guard()
            seen.add(path)
        require(seen == set(rows), 'incomplete archive')
    require(exact_files(stage) == set(rows), 'staged path set')
    # Independent byte readback; original receiver buffers are no longer used.
    for path, row in sorted(rows.items()):
        pause_guard()
        verify_bytes((stage / path[1:]).read_bytes(), row)
    # Re-check all old asset identities and exact path set after staging;
    # any identity that changed since the previous full hash is hashed again.
    after, old_receipt = verify_old(device)
    require(after==prior, 'old manifest changed during transfer')
    pause_guard()
    _, final = preflight()
    # Verify the exact no-clobber target while old tree remains unchanged.
    rename_noreplace(stage / 'v3', TARGET / 'assets/v3')
    sync_directory(TARGET / 'assets')
    require(exact_files(TARGET / 'assets') == set(prior) | set(rows), 'combined path set')
    combined = dict(prior)
    combined.update({path: {'hash': row['cfhash'], 'size': row['bytes']} for path, row in rows.items()})
    require(len(combined) == 4802, 'combined count')
    receipt_dir = TARGET / 'evidence'
    result = {'schema': 1, 'ledgerSha256': sha(raw), 'manifestSha256': MANIFEST_SHA,
              'priorCloudflareManifestSha256': OLD_ROUTES, 'priorSourceIndexSha256': OLD_INDEX,
              'verifiedOldPaths': len(prior), 'oldReadbackBatches': old_receipt.sequence, 'oldReadbackLastSha256': old_receipt.previous,
              'verifiedNewPaths': len(rows), 'newBytes': V3_BYTES,
              'combinedPaths': len(combined), 'combinedCloudflareManifestSha256': sha(encoded({'manifest': combined})),
              'initialFullIO': before, 'finalFullIO': final, 'utc': time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()),
              'state': 'external staging verified; not deployed'}
    # Private receipt outside public tree, no previous evidence modified.
    with (receipt_dir / RECEIPT).open('xb') as f:
        f.write(encoded(result))
        f.flush()
        os.fsync(f.fileno())
    sync_directory(receipt_dir)
    stage.rmdir()  # only this exact empty staging directory; no recursive removal
    print(json.dumps(result, sort_keys=True))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=('stream', 'receive', 'preflight', 'ledger-check', 'journal-check'))
    args = parser.parse_args()
    if args.action == 'stream':
        stream()
    elif args.action == 'receive':
        receive()
    elif args.action == 'journal-check':
        journal_check()
    elif args.action == 'preflight':
        _, rates = preflight(create=True)
        print(json.dumps({'external': str(TARGET), 'fullIO': rates, 'ready': True}))
    else:
        path = Path(__file__).resolve().with_name('optional-host-ledger.json')
        _, rows, parts = parse_ledger(path.read_bytes())
        print(f'Exact ledger: {len(parts)} chunks, {len(rows)} public paths, {sum(r["bytes"] for r in rows.values())} bytes; no transfer')


if __name__ == '__main__':
    main()
