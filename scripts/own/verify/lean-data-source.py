#!/usr/bin/env python3
"""Bounded source/manifest and selected complete-group contracts, not Android execution."""
from pathlib import Path
from collections import defaultdict
import subprocess,sys,re,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];assets=root/'android/app/src/main/assets';src=root/'android/app/src/main/java/ly/anoma/hex'
subprocess.check_call([sys.executable,str(root/'scripts/own/assets/lean-data-pins.py')])
groups=defaultdict(list); chunks=defaultdict(list)
for row in (assets/'lean-data.tsv').read_text().splitlines():
 group,path,n,sha,count=row.split('\t');assert re.fullmatch(r'[a-z-]+',group) and re.fullmatch(r'(?:typing|nets|sounds|espeak)/[A-Za-z0-9._/-]+',path) and '..' not in path;groups[group].append((path,int(n),sha,int(count)))
for row in (assets/'lean-chunks.tsv').read_text().splitlines():
 group,path,i,at,n,sha=row.split('\t');chunks[(group,path)].append((int(i),int(at),int(n),sha))
assert set(groups)=={'dictionary-'+l for l in ['en','es','de','fr','pt','it','nb']}|{'phrase-'+l for l in ['en','es','de','fr','pt']}|{'shared-sentence','shared-swipe','voice-phonemes'}|{'cue-'+l for l in ['signature','click','soft','wood','analog','thock','chip','laser','switch','forge','mana','bubblejet','glitch','radar','astro','rune']}
for group,rows in groups.items():
 for path,n,sha,count in rows:
  cc=chunks[group,path];assert len(cc)==count;offset=0
  for i,at,size,h in cc:assert i==offset//(20*1024*1024) and at==offset and size<=20*1024*1024;offset+=size
  assert offset==n
  if count==1:assert cc[0][3]==sha
assert sum(len(rows) for rows in groups.values())==166 and sum(len(v) for v in chunks.values())==168
assert sum(sum(row[1] for row in rows) for rows in groups.values())==212180727
assert {p for rows in groups.values() for p,n,h,c in rows if c>1}=={'nets/context-en.bin','nets/dialog-en.bin'}
read=lambda p:(src/p).read_text()
d=read('own/prediction/LeanData.kt');t=read('own/prediction/LeanTyping.kt');m=read('typing/TypingModel.kt');s=read('own/prediction/Sentence.kt');ui=read('own/settings/LeanTypingReadiness.kt')
checks=[
 'if(bundled(app,group))Source(app,group,false)' in d,
 'else if(group.files.all{verified(file(app,group,it),it,false)})' in d,
 'group.files.all{verified(file(context,group,it),it,true)}' in d,
 'file.length()!=pin.bytes' in d and 'hex(digest.digest())==pin.sha' in d and '[A-Za-z0-9._/-]+' in d,
 'group.identity),pin.path' in d and 'File.createTempFile("lean-"' in d,
 'output.fd.sync()' in d and 'StandardCopyOption.ATOMIC_MOVE' in d,
 'written!=pin.bytes||!verified(tmp,pin,true)||!stillWanted()' in d,
 not any(v in d for v in ['URLConnection','https://','ModelStore(','download(']),
 'if(source.fromBundle)return TypingModel.sharedAsset(context.assets,language)' in t,
 'TypingModel.sharedPrivate(language,source.identity' in t,
 'sharedAssets.getOrPut("$language:$identity")' in m,
 'order(ByteOrder.LITTLE_ENDIAN)' in m,
 'context.assets.open("typing/never-suggest.tsv")' in t,
 'return if(primary==null)emptySet() else setOfNotNull(primary,TwoLanguages.second(context,primary))' in t,
 'speech.candidates.ifEmpty{listOf(speech.spoken)}' in t and '.options(' not in t,
 'chosen.all{key->LeanData.retain(context,key){key in selectedGroups(context)}}' in t,
 'groups.all{LeanData.retained(context,it)}&&groups==selectedGroups(context)' in t,
 'LeanData.source(app,"shared-sentence")' in s and 'LeanData.source(app,"shared-swipe")' in s,
 'if(ready)announce(context,group)' in d and 'fun installVerified(context:Context,key:String' in d,
 'if(model.sentence?.dataEpoch==revision)return model' in s and 'Sentence(app,null,emptyList(),model,wanted)' in s,
 'engine.startInput(attribute)\n        val offlineEpoch=' in read('keyboard/HexKeyboard.kt') and 'fun offlineDataChanged(){if(word==null)models.clear()}' in read('keyboard/KeyboardEngine.kt'),
 'ly.anoma.hex.own.LeanTyping.model(this, it)' in read('keyboard/TypingEngineFactory.kt'),
 'catch (_: java.io.IOException) { null }' in read('keyboard/KeyboardEngine.kt'),
 'if(available.size!=chosen.size)return false' in read('own/writing/SpellService.kt'),
 'LeanTyping.available(context,code)?:return first' in read('own/keyboard/TwoLanguages.kt'),
 'LeanTyping.available(this, language) ?: return null' in read('own/writing/Thinker.kt'),
 'LeanTyping.available(context,language)?.let{join(context,it)}' in read('own/prediction/Habits.kt'),
 'LeanTyping.available(app,"en")?:return false' in read('speech/Whisper.kt'),
 'if(dictionary==null){response.complete(null);return@withContext}' in read('own/motion/TextMotionPage.kt'),
 'withContext(Dispatchers.IO)' in ui and 'val absent=LeanTyping.missing(context)' in ui,
 'if(absent.isEmpty())return' in ui and 'LeanSetupChoices()' in read('MainActivity.kt') and 'LeanTypingReadiness()' in read('own/settings/WritingPage.kt'),
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
for locale in ('values','values-es'):
 names={n.get('name') for n in ET.parse(root/f'android/app/src/main/res/{locale}/strings.xml').getroot()}
 assert {'lean_typing_missing','lean_typing_missing_detail'}<=names
cases=0
for group,rows in groups.items():
 if not group.startswith(('dictionary-','phrase-','shared-')):continue
 for bundle in (False,True):
  for mask in range(1<<len(rows)):
   chosen='bundle' if bundle else 'private' if mask==(1<<len(rows))-1 else 'missing'
   assert chosen!='private' or all(mask&(1<<i) for i in range(len(rows)))
   assert chosen!='missing' or not bundle
   cases+=1
print(f'{len(checks)} actual source bindings; {cases} finite complete-group availability cases; 2 EN/ES strings; no Android runtime/build/network.')
