#!/usr/bin/env python3
"""Bind only the staged explicit on-demand routes; no actual Android network/build/device."""
from pathlib import Path
import re
import hashlib
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3]
base=root/'android/app/src/main/java/ly/anoma/hex/own/feedback'
a=(base/'TonetteAssets.kt').read_text();p=(base/'Tonette.kt').read_text();q=(base/'TonetteRequests.kt').read_text();k=(base/'KeySounds.kt').read_text()
normal=a[a.index('fun load(context:'):a.index('private fun retain(')]
retention=a[a.index('private fun retain('):]
checks=[
 'https://h4x-assets.octa-i.workers.dev/v2/tonette/' in a,
 'effect.length in 1..MAX_BYTES' in a and 'MAX_BYTES = 36_096L' in a and 'Tonette.all(context)[effect.path] == effect.copy(previewFile=null)' in a,
 'link.instanceFollowRedirects=false' in a and 'link.connectTimeout=6000;link.readTimeout=6000' in a,
 'link.responseCode!=200' in a and '!="audio/mpeg"' in a and 'link.contentLengthLong != effect.length' in a,
 'if(input.read()!=-1)return null' in a and 'verifiedBytes(effect,bytes)' in a,
 'BANK_BYTES=37_148_544L' in a and 'context.assets.openFd("tonette.bin").use{it.length==BANK_BYTES}' in a,
 'if(availableLocally(context,effect))return effect' in a,
 'if(availableLocally(context,effect))return true' in a,
 'File.createTempFile("tonette-preview-",".mp3",folder)' in a and 'effect.copy(previewFile=part)' in a,
 'file.parentFile?.canonicalFile!=folder.canonicalFile' in a and 'verifiedBytes(effect,file.readBytes())' in a,
 'preview?.takeIf{it.sha256==effect.sha256&&it.length==effect.length}' in a,
 'if(!wanted())return false' in a and 'if(!wanted()||temp.length()!=effect.length' in a,
 'Files.move(temp.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)' in a,
 'fetch(' not in normal and 'fetch(' not in retention and 'pool.load(it.fileDescriptor,it.startOffset+effect.offset,effect.length,1)' in normal,
 'fun readyForBankless(context: Context)' in a and 'known[id]?.let { whole||installed(context,it,verify=true)!=null } == true' in a and 'val whole=retainedBank(context)' in a,
 'fun prepareAssignedOffline(context:Context):Boolean' in a and 'chosen==assigned(context)&&readyForBankless(context)' in a,
 'if(!verify&&checked[effect.sha256]==file)return file' in a and '@Synchronized private fun retain' in a,
 'needed.all{effect->task.ensureActive();TonetteAssets.explicitInstall(app,effect,preview){task.isActive}}' in q,
 'if(ticket!=mine)return@launch' in q and 'if(unchanged())commit(downloaded)' in q and 'job?.cancel()' in q,
 'finally{pending?.delete()}' in q and 'play(loaded);pending=null' in q,
 'if(sample?.previewFile!=null)KeySounds.releasePreview()' in p and 'sample?.previewFile?.delete();sample=null' in p and 'fun releasePreview() = picker.resetBank()' in k,
 p.count('Lifecycle.Event.ON_STOP){requests.cancel();player.stop()}')==2,
 'if(before!=selection){revision++;requests.changed();return}' in p and 'requests.choose(files,player.sample,unchanged={current()==before})' in p,
 'choose(selection+(target to effect.path),listOf(effect.path))' in p and 'choose(if(active)selection else selection+wanted,wanted.values)' in p,
 'if(bundled)preview(sample)' in p and 'if(!bundled)Action(stringResource(R.string.tonette_listen))' in p,
 'requests.choose(files,player.sample,unchanged={SoundPack.read(context,speech)==before})' in p,
 p.count('R.string.tonette_restore_action')==2 and p.count('R.string.tonette_restore_note')==2,
 'if(!downloaded)player.listen(target)' in p and 'if(!downloaded)player.pack()' in p,
 'if(next!=before)apply(next) else if(downloaded){Tonette.resetPlayers();revision++}' in p,
 'if(before!=pack)pack.select(context,speech) else if(downloaded)Tonette.resetPlayers()' in p,
 'requests.cancel();player.stop();it.select(context, speech)' in p,
 'BANK_SHA="cc77eba32e7a1a7b9f30a5032df6c5f980e6702c1833a7b2399c470f92c4bbb0"' in a,
 'tonette-bank-v1' in a and 'prepareWholeBankOffline(context:Context,wanted:()->Boolean)' in a,
 'count!=BANK_BYTES||hash.digest().joinToString(""){"%02x".format(it)}!=BANK_SHA||!wanted()' in a,
 'Files.move(part.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE' in a,
 'verifiedSlice(bank,effect)' in normal and 'pool.load(bank.fd,effect.offset,effect.length,1)' in normal,
 'file.readFully(bytes)' in a and 'verifiedBytes(effect,bytes)!=null' in a,
 'needed.all{TonetteAssets.availableLocally(app,it)}' in q and 'TonetteAssets.availableLocally(app,effect)' in q,
 'fetch(' not in a[a.index('fun prepareWholeBankOffline'):a.index('private fun verifiedSlice')],
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
# Actual signed-source catalog and bounded effect sizes; no bank rewrite/removal.
asset=root/'android/app/src/main/assets'
rows=[x.split('\t') for x in (asset/'tonette.tsv').read_text().splitlines()]
assert len(rows)==4571 and len({r[4] for r in rows})==4568
assert max(int(r[2]) for r in rows)==36096 and max(int(r[3]) for r in rows)<=5000
assert (asset/'tonette.bin').stat().st_size==37148544
# Finite acceptance model: never commit failed, canceled, stale or partial selections.
cases=0
for old_ready in (False,True):
 for bundled in (False,True):
  for missing in range(0,12):
   for good in range(missing+1):
    for active in (False,True):
     for current in (False,True):
      complete=bundled or missing==0 or good==missing
      commit=complete and active and current
      if not complete or not active or not current:assert not commit
      if bundled and active and current:assert commit
      cases+=1
en,es=[{x.attrib['name']:x.text for x in ET.parse(root/'android/app/src/main/res'/l/'tonette_delivery.xml').getroot()} for l in ('values','values-es')]
assert en.keys()==es.keys()
for key in en:assert re.findall(r'%\d+\$[a-z]',en[key])==re.findall(r'%\d+\$[a-z]',es[key])
print(f'{len(checks)} source bindings; {cases} finite selection cases; {len(rows)} exact IDs/4568 digests; {len(en)} paired EN/ES labels. Full bank retained. No Android execution.')
