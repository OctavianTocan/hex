#!/usr/bin/env python3
"""Verify already-produced standard bundletool signed split APKs. No signing,
network, publication or raw executable delivery. All outputs are exact
platform APKs, bound to verified full package native stage/version/cert.
"""
import argparse, hashlib, json, pathlib, re, subprocess, zipfile
import importlib.util
_spec=importlib.util.spec_from_file_location("h4x_native_stage",pathlib.Path(__file__).with_name("stage_native_compat.py"))
_common=importlib.util.module_from_spec(_spec);_spec.loader.exec_module(_common)
GROUPS,BASE,sha,output=_common.GROUPS,_common.BASE,_common.sha,_common.output

def require(ok,message):
 if not ok:raise ValueError(message)
def entry_sha(z,name):
 h=hashlib.sha256()
 with z.open(name) as f:
  while b:=f.read(262144):h.update(b)
 return h.hexdigest()
def main():
 p=argparse.ArgumentParser();p.add_argument('--apk-set',type=pathlib.Path,required=True);p.add_argument('--native-stage',type=pathlib.Path,required=True);p.add_argument('--sdk-tools',type=pathlib.Path,required=True);p.add_argument('--output',type=pathlib.Path,required=True);a=p.parse_args()
 stage=json.loads((a.native_stage/'native-stage.json').read_text());require('qaUnsigned' not in stage,'Unsigned QA native stage cannot verify a production signed package set');code=stage['versionCode'];name=stage['versionName'];cert=stage['certificateSha256']
 require(stage['schema']==1 and stage['package']=='com.octaviantocan.hex' and type(code)==int and code>0 and re.fullmatch('[a-f0-9]{64}',cert) and set(stage['groups'])==set(GROUPS),'Invalid exact native stage')
 require(a.output.is_absolute() and not a.output.exists(),'Choose a new explicit package-set output directory (no overwrites)')
 root=pathlib.Path(__file__).resolve().parents[3];assets=root/'android/app/src/main/assets'
 omitted={r.split('\t')[1] for r in (assets/'lean-data.tsv').read_text().splitlines()}|{'tonette.bin','whisper-tiny.bin','tinyasr/silero_vad.onnx.gz.bin','tinyasr/tinylid.bin.gz.bin','ears/firered-vad.gguf','freya/pieces.model','freya/language.tlm'}
 pins=[r.split('\t') for r in (assets/'optional-fonts.tsv').read_text().splitlines()];omitted|={f'smart/{row[1]}.ttf' for row in pins if row[0]=='smart'}
 font_hashes={row[3] for row in pins if row[0]=='resource'}
 a.output.mkdir(mode=0o700,parents=False);verified={}
 with zipfile.ZipFile(a.apk_set) as outer:
  apk_members=[m for m in outer.namelist() if m.endswith('.apk')]
  require(len(apk_members)==7 and len(set(apk_members))==7,'Expected exactly one base and six on-demand APKs, no required config/standalone splits')
  for i,member in enumerate(apk_members):
   info=outer.getinfo(member);require(0<info.file_size<=64_000_000,'Package bound')
   staged=a.output/f'candidate-{i}.apk'
   with outer.open(info) as inp,staged.open('xb') as out:
    while chunk:=inp.read(262144):out.write(chunk)
   signed=output([a.sdk_tools/'apksigner','verify','--min-sdk-version','29','--print-certs',staged])
   require(re.findall(r'^Signer #\d+ certificate SHA-256 digest: ([a-f0-9]{64})$',signed,re.M)==[cert],'Wrong or ambiguous signer')
   badging=output([a.sdk_tools/'aapt2','dump','badging',staged]);lines=re.findall(r"^package: ([^\n]+)",badging,re.M)
   require(len(lines)==1,'Package identity unavailable')
   fields=dict(re.findall(r"([A-Za-z]+)='([^']*)'",lines[0]))
   require(fields.get('name')=='com.octaviantocan.hex' and fields.get('versionCode')==str(code),'Wrong package/version')
   group=fields.get('split','base')
   require(group in {'base',*GROUPS} and group not in verified,'Unknown or duplicate feature split')
   require(fields.get('versionName')==name if group=='base' else fields.get('versionName','') in ('',name),'Wrong version name')
   with zipfile.ZipFile(staged) as apk:
    names=apk.namelist();require(len(set(names))==len(names),'Duplicate APK entry')
    native={n for n in names if n.startswith('lib/') and n.endswith('.so')}
    if group=='base':
     require(native=={'lib/arm64-v8a/'+BASE},'Starter base contains unintended native feature library')
     require(re.findall(r"^(?:sdkVersion|minSdkVersion):'([0-9]+)'$",badging,re.M)==['29'],'Wrong starter minimum')
     require(not {'assets/'+n for n in omitted}&set(names),'Optional data remains bundled in starter')
     require({'assets/typing/never-suggest.tsv','assets/tonette.tsv','assets/models/own.txt','assets/models/voices.txt','assets/lean-data.tsv','assets/lean-chunks.tsv'}<=set(names),'Missing required starter catalog/safety data')
     require('classes.dex' in names and 'resources.arsc' in names and apk.getinfo('resources.arsc').compress_type==zipfile.ZIP_STORED,'Missing runtime or resources table not stored')
     require(entry_sha(apk,'assets/h4x-changelog.json')==stage['changelogSha256'],'Starter changelog differs from exact full source')
     require(not any(entry_sha(apk,n) in font_hashes for n in names if n.startswith('res/') and not n.endswith('/')),'Optional font binary remains in starter')
    else:
     require(native=={'lib/arm64-v8a/'+n for n in GROUPS[group]},'Wrong feature native files')
     require(not any(re.fullmatch(r'classes\d*\.dex',n) or n.startswith('assets/') for n in names),'Unexpected code or assets in native-only feature APK')
     for row in stage['groups'][group]:
      lib='lib/arm64-v8a/'+row['name'];require(apk.getinfo(lib).file_size==row['size'] and entry_sha(apk,lib)==row['sha256'],'Native binary differs from verified full bytes')
   target=a.output/(f'hex-{code}-starter.apk' if group=='base' else f'hex-{code}-{group}.apk');staged.rename(target)
   verified[group]={'split':group,'file':target.name,'size':target.stat().st_size,'sha256':sha(target)}
 require(set(verified)=={'base',*GROUPS},'Incomplete feature set')
 body={'schema':1,'package':stage['package'],'versionCode':code,'versionName':name,'minSdk':29,'certificateSha256':cert,'base':verified['base'],'features':[verified[group] for group in GROUPS]}
 manifest=a.output/f'hex-{code}-features.json';manifest.write_text(json.dumps(body,sort_keys=True,indent=2)+'\n')
 require(manifest.stat().st_size<=100000,'Manifest size')
 receipt={'sourceRevision':stage['revision'],'fullApkSha256':stage['fullSha256'],'manifestSha256':sha(manifest),'artifacts':verified,'totalBytes':sum(v['size'] for v in verified.values()),'baseBytes':verified['base']['size']}
 (a.output/'verified-feature-set.json').write_text(json.dumps(receipt,sort_keys=True,indent=2)+'\n')
 print(f"Verified signed base {receipt['baseBytes']:,} bytes and six complete features; total {receipt['totalBytes']:,} bytes. No install or publication.")
if __name__=='__main__':main()
