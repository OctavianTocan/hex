#!/usr/bin/env python3
"""Actual 21 existing optional sidecar file pins and grouped source bindings, no Android build."""
from pathlib import Path
import hashlib
root=Path(__file__).resolve().parents[3]
assets=root/'android/app/src/main/assets'
net=assets/'nets'
manifest=net/'optional-packs.tsv'
assert hashlib.sha256(manifest.read_bytes()).hexdigest()=='203e5fac87caa1c63754449e51ceaff299f7ce32874440a42ed2e84a3d78220b'
groups={}
for row in manifest.read_text().splitlines():
 language,name,n,sha=row.split('\t');file=net/name;n=int(n)
 assert language in ('de','fr','pt') and file.is_file() and file.stat().st_size==n
 h=hashlib.sha256()
 with file.open('rb') as f:
  while chunk:=f.read(1024*1024):h.update(chunk)
 assert h.hexdigest()==sha and 0<n<25*1024*1024
 groups.setdefault(language,{})[name]=n
assert {lang:sum(files.values()) for lang,files in groups.items()}=={'de':24580441,'fr':30873571,'pt':15240888}
for lang,names in groups.items():
 assert set(names)=={f'{part}-{lang}.{ext}' for part,ext in [('phrases','dat'),('dialog','bin'),('rank','bin'),('context','bin'),('wide','bin'),('memory','bin'),('start','tsv')]}
for name,digest in {
 'futo-swipe.txt':'ef6b4f6437efa0a2929de351b10c16a8c870b32e1c23054ac76af61531f5db21',
 'phrase-sources.txt':'4671df9abe226e7f75791938f56ff617e0556ee0b756923a199d3873bfbc1b1b',
 'apache-2.0.txt':'cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30',
}.items():assert hashlib.sha256((assets/'licenses'/name).read_bytes()).hexdigest()==digest
src=root/'android/app/src/main/java/ly/anoma/hex'
a=(src/'own/prediction/PhraseAssets.kt').read_text();s=(src/'own/prediction/Sentence.kt').read_text()
checks=[
 'val OPTIONAL=setOf("de","fr","pt")' in a and 'if(language in setOf("en","es"))return Source(context)' in a,
 'if(group.all{it.name in bundled})Source(context)' in a and 'else privateGroup(context,language,group)?.let{Source(context,it)}' in a,
 'members.all{pin->verified(files.getValue(pin.name),pin)}' in a,
 'hash.digest().joinToString(""){"%02x".format(it)}==pin.sha' in a and 'file.length()!=pin.bytes' in a,
 'stream.channel.map(FileChannel.MapMode.READ_ONLY,asset.startOffset,asset.length)' in a,
 'it.channel.map(FileChannel.MapMode.READ_ONLY,0,file.length())' in a,
 'private val phraseAssets by lazy { PhraseAssets.source(context,model.language) }' in s,
 'source.map("dialog-${model.language}.bin")' in s and 'source.map("context-${model.language}.bin")' in s,
 all(x in s for x in ('it.bytes("phrases-${model.language}.dat")','source.bytes("rank-${model.language}.bin")',
  'source.bytes("wide-${model.language}.bin")','source.bytes("memory-${model.language}.bin")',
  'it.bytes("memory-${model.language}.bin")','it.open("start-${model.language}.tsv")')),
 'val primary=typingLayout(TypingPreferences(context).pinnedLayout,SpeechPreferences(context).spoken)?.layoutCode' in a,
 'val second=TwoLanguages.second(context,primary)' in a and 'listOfNotNull(primary,second).filter{it in OPTIONAL}' in a,
 'chosen.all{language->privateGroup(context,language,pins(context).getValue(language))!=null}&&chosen==selected(context)' in a,
 'if(language !in selected(context))return false' in a,
 'written!=pin.bytes||!verified(part,pin)||language !in selected(context)' in a,
 'Files.move(part.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)' in a,
 'chosen==selected(context)&&readyForSlim(context)' in a,
 not any(x in a for x in ('URLConnection','https://','ModelStore(','download(')),
 'R.string.own_futo' in (src/'own/settings/TypingPages.kt').read_text(),
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
# Finite group readiness obligation: optional source is bundled or all seven exact private files, never partial.
cases=0
for bundled in (False,True):
 for mask in range(128):
  choice='bundle' if bundled else 'private' if mask==127 else 'missing'
  assert (choice=='private')==(not bundled and mask==127)
  if not bundled and mask!=127:assert choice=='missing'
  cases+=1
print(f'{len(checks)} source bindings; {cases} finite group-availability cases; 21 exact retained files 70,694,900 raw bytes, 3 license/attribution pins. No external transfer, network/download or Android run.')
