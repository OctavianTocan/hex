#!/usr/bin/env python3
"""Exercise the actual own gate in an isolated synthetic git repository and zip fixture (not signed APK proof)."""
import argparse
import json
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile

SCRIPT = Path(__file__).resolve().with_name('release_receipt.py')


def one(root):
    root = Path(root); command = root / 'scripts/own/verify/release_receipt.py'
    command.parent.mkdir(parents=True); shutil.copyfile(SCRIPT, command)
    evidence = command.parent / 'evidence/check.md'; evidence.parent.mkdir()
    for filename in ('AGENTS.md', 'android/AGENTS.md', 'android/CONTRACTS', 'scripts/own/release-notes.md'):
        f = root / filename; f.parent.mkdir(parents=True, exist_ok=True); f.write_text('synthetic\n')
    def git(*args): return subprocess.check_output(['git', '-C',str(root),*args],stderr=subprocess.STDOUT,text=True).strip()
    git('init','-q'); git('config','user.name','Synthetic QA'); git('config','user.email','fixture@example.invalid'); git('add','.'); git('commit','-qm','QA source')
    candidate = git('rev-parse','HEAD'); evidence.write_text(f'## Exact candidate\n{candidate}\n## Production checks\nSynthetic contract fixture only.\n'); git('add','.'); git('commit','-qm','Evidence'); revision=git('rev-parse','HEAD')
    work=root/'artifacts'; work.mkdir(); prepared=work/'prepared.json'; receipt=work/'receipt.json'; apk=work/'app.zip'; version=work/'version'
    code=int(git('show','-s','--format=%ct','HEAD'))//60; name='0.2.4-fixture'; version.write_text(f'{code}\n{name}\n{revision}\n')
    with zipfile.ZipFile(apk,'w') as archive: archive.writestr('assets/h4x-changelog.json',json.dumps({'releases':[{'versionCode':code,'versionName':name}]}))
    prepare=['prepare','--candidate',candidate,'--evidence',str(evidence),'--out',str(prepared)]
    signed=['--prepared',str(prepared),'--receipt',str(receipt),'--apk',str(apk),'--version-file',str(version),'--min-sdk','31','--package','com.octaviantocan.hex']
    n=0
    def runs(expect,*args):
        nonlocal n
        result=subprocess.run(['python3','-I',str(command),*args],cwd=root,text=True,capture_output=True)
        assert (result.returncode==0)==expect, f'{args}: {result.stdout} {result.stderr}'
        n+=1
    runs(False,'check-source','--prepared',str(prepared)); runs(True,*prepare); runs(True,'check-source','--prepared',str(prepared)); runs(False,'check-artifact',*signed)
    runs(True,'attest',*signed,'--changelog','true','--ears','true'); runs(True,'check-artifact',*signed)
    original=receipt.read_bytes(); j=json.loads(original); j['artifact']['sha256']='0'*64;receipt.write_text(json.dumps(j));runs(False,'check-artifact',*signed);receipt.write_bytes(original)
    preserved=prepared.read_bytes(); j=json.loads(preserved); j['governingFiles']['android/CONTRACTS']='0'*64;prepared.write_text(json.dumps(j));runs(False,'check-source','--prepared',str(prepared));prepared.write_bytes(preserved)
    before=apk.read_bytes();apk.write_bytes(before+b'extra');runs(False,'check-artifact',*signed);apk.write_bytes(before)
    bogus=signed[:]; bogus[-1]='other.app';runs(False,'check-artifact',*bogus)
    version.write_text(f'{code+1}\n{name}\n{revision}\n');runs(False,'check-artifact',*signed);version.write_text(f'{code}\n{name}\n{revision}\n')
    (root/'android/CONTRACTS').write_text('dirty while releasing\n');runs(False,'check-source','--prepared',str(prepared));git('restore','android/CONTRACTS')
    runs(True,'check-artifact',*signed)
    (root/'android/CONTRACTS').write_text('source changed after QA\n');git('add','android/CONTRACTS');git('commit','-qm','Untested source');runs(False,'check-source','--prepared',str(prepared));runs(False,*prepare)
    return n

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--out',required=True,type=Path);args=parser.parse_args();args.out.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='release-contract-',dir=args.out) as folder:
        print(f'{one(folder)} real release-gate positive/negative fixture controls; exact source/evidence, tampered/missing receipt/artifact, wrong identity, dirty/untested source; 0 broken. Fixture ZIP is not signed-artifact proof.')
