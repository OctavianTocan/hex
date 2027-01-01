#!/usr/bin/env python3
"""Stage only ten exact data-backed native binaries from an already normally
verified signed FULL own APK. Never rebuild or obtain signing credentials.
Run on the already authorized build/signer host only after disk/release gates.
"""
import argparse, hashlib, json, pathlib, re, subprocess, zipfile
import importlib.util
_spec=importlib.util.spec_from_file_location("h4x_native_stage",pathlib.Path(__file__).with_name("stage_native_compat.py"))
_common=importlib.util.module_from_spec(_spec);_spec.loader.exec_module(_common)
GROUPS,BASE,sha,output=_common.GROUPS,_common.BASE,_common.sha,_common.output
if not __debug__:raise RuntimeError("Native stage must run with normal checks enabled")
def main():
 p=argparse.ArgumentParser();p.add_argument('--apk',type=pathlib.Path,required=True);p.add_argument('--version-file',type=pathlib.Path,required=True);p.add_argument('--prepared',type=pathlib.Path,required=True);p.add_argument('--receipt',type=pathlib.Path,required=True);p.add_argument('--sdk-tools',type=pathlib.Path,required=True);p.add_argument('--output',type=pathlib.Path,required=True);a=p.parse_args()
 assert a.output.is_absolute() and not a.output.exists(), 'Choose a new explicit staging directory (no overwrites)'
 code_s,name,revision=a.version_file.read_text().splitlines();code=int(code_s);assert re.fullmatch('[a-f0-9]{40}',revision)
 apk=a.apk.resolve(strict=True);before=sha(apk);badging=output([a.sdk_tools/'aapt2','dump','badging',apk]);
 package=re.findall(r"^package: name='([^']+)' versionCode='([^']+)' versionName='([^']+)'",badging,re.M)
 assert package==[('com.octaviantocan.hex',str(code),name)],package
 minimum=re.findall(r"^(?:sdkVersion|minSdkVersion):'([0-9]+)'$",badging,re.M);assert minimum==['29'],minimum
 signing=output([a.sdk_tools/'apksigner','verify','--print-certs',apk]);cert=re.findall(r'^Signer #\d+ certificate SHA-256 digest: ([a-f0-9]{64})$',signing,re.M);assert len(cert)==1
 verifier=pathlib.Path(__file__).resolve().parents[1]/'verify/release_receipt.py'
 subprocess.check_call(['python3','-I',str(verifier),'check-artifact','--prepared',str(a.prepared),'--receipt',str(a.receipt),'--apk',str(apk),'--version-file',str(a.version_file),'--package','com.octaviantocan.hex','--min-sdk','29'])
 all_names={f'lib/arm64-v8a/{name}' for names in GROUPS.values() for name in names}|{f'lib/arm64-v8a/{BASE}'}
 a.output.mkdir(mode=0o700,parents=False)
 with zipfile.ZipFile(apk) as z:
  native=[n for n in z.namelist() if n.startswith('lib/') and n.endswith('.so')];assert len(native)==len(set(native)) and set(native)==all_names
  changelog=hashlib.sha256(z.read("assets/h4x-changelog.json")).hexdigest()
  groups={}
  for group,names in GROUPS.items():
   folder=a.output/group/'arm64-v8a';folder.mkdir(mode=0o700,parents=True)
   staged=[]
   for lib in names:
    info=z.getinfo(f'lib/arm64-v8a/{lib}');target=folder/lib;h=hashlib.sha256();count=0
    assert 0<info.file_size<=16_000_000
    with z.open(info) as source,target.open('xb') as out:
     while block:=source.read(262144):h.update(block);out.write(block);count+=len(block)
    assert count==info.file_size and sha(target)==h.hexdigest()
    staged.append({'name':lib,'size':count,'sha256':h.hexdigest()})
   groups[group]=staged
 assert sha(apk)==before, 'Source package changed during staging'
 data={'schema':1,'package':'com.octaviantocan.hex','versionCode':code,'versionName':name,'revision':revision,'minSdk':29,'certificateSha256':cert[0],'fullSha256':before,'changelogSha256':changelog,'groups':groups}
 (a.output/'native-stage.json').write_text(json.dumps(data,sort_keys=True,indent=2)+'\n')
 print(f'Staged exact verified signed version {code}, {sum(len(n) for n in GROUPS.values())} native libraries; no change to full APK.')
if __name__=='__main__':main()
