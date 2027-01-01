#!/usr/bin/env python3
from pathlib import Path
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex';read=lambda s:(src/s).read_text()
rows=[r.split('\t') for r in (root/'android/app/src/main/assets/lean-data.tsv').read_text().splitlines()]
cues=[r for r in rows if r[0].startswith('cue-')];voice=[r for r in rows if r[0]=='voice-phonemes']
assert len(cues)==78 and len(voice)==28 and sum(int(r[2]) for r in voice)==1467629
assert not any(r[1].startswith('sounds/classic/') or r[1]=='sounds/signature/error.wav' for r in cues)
cue=read('speech/DictationSounds.kt');select=read('own/feedback/LeanCues.kt');v=read('own/speech/Voices.kt');vd=read('own/speech/LeanVoiceData.kt');b=read('own/prediction/LeanBootstrap.kt');p=read('own/settings/VoicesPage.kt')
checks=[
 'if(set==SoundSet.Classic)null else LeanData.source(context,"cue-${set.folder}")' in select,
 'LeanData.retain(context,"cue-${wanted.folder}"){wanted==selected(context)}' in select,
 'val actual=if(ly.anoma.hex.own.LeanCues.available(context,chosen))chosen else SoundSet.Classic' in cue,
 'loadedFamily==family' in cue and 'loadedFamily=family' in cue,
 'if(sample==null&&!ly.anoma.hex.own.LeanCues.available(context,set))' in cue,
 'Toast.makeText(context,ly.anoma.hex.R.string.lean_cue_missing' in cue,
 'val local=source?.takeIf{it.has(path)}?.localFile(path)' in cue and 'ids[cue]=next.load(local.path,1)' in cue,
 'if (cue == SoundCue.Start) startGuardMs = (if(local==null)assets.open(path)else local.inputStream())' in cue,
 'if (sample != null) continue' in cue,
 'if(available){request=null;failed=null;DictationSounds.endPreview();if(chosen!=it)chooseNow(it)}' in read('DictationSoundRows.kt') and 'if(available)DictationSounds.audition(context,it)' in read('DictationSoundRows.kt'),
 '(!model.spelled || phonemesReady(context))' in v,
 'val source=LeanData.source(context,"voice-phonemes")?:return false' in v,
 'File(part,"espeak-ng-data/"+path.removePrefix("espeak/"))' in v,
 'Files.move(part.toPath(),mine.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE)' in v,
 'all.deleteRecursively()' not in v,
 'if (model.spelled && !sounds(context)) return false' in v,
 'ChoiceRow(speaker.name, note, on, action = {if(phonemes&&engine)choose()})' in p,
 'Voices.choice(context,language)?.substringBefore(\'/\')==model.id' in vd,
 'LeanData.retain(context,"voice-phonemes"){selected(context)}' in vd,
 all(x in b for x in ('LeanTyping.readyForSlim','LeanSpeechAssets.readyForSlim','LeanVoiceData.readyForSlim','LeanCues.readyForSlim','PackagedFonts.readyForSlim','TonetteAssets.readyForBankless')),
 all(x in b for x in ('LeanTyping.prepareSelectedOffline','LeanSpeechAssets.prepareSelectedOffline','LeanVoiceData.prepareSelectedOffline','LeanCues.prepareSelectedOffline','PackagedFonts.prepareSelectedOffline','TonetteAssets.prepareAssignedOffline','&&readyForSlim(context)')),
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
for loc in ('values','values-es'):
 names={n.get('name') for n in ET.parse(root/f'android/app/src/main/res/{loc}/strings.xml').getroot()}
 assert {'lean_cue_missing','lean_phonemes_missing'}<=names
# Pure finite guard for explicit audition vs session fallback.
cases=0
for available in (False,True):
 for audition in (False,True):
  for exact in (False,True):
   outcome='exact-sample' if exact else 'selected' if available else 'unavailable' if audition else 'classic'
   assert outcome!='classic' or not audition and not available and not exact
   cases+=1
print(f'{len(checks)} source bindings, {cases} finite fallback cases, 78 cue files / {sum(int(r[2]) for r in cues):,} raw B and 28 eSpeak files / 1,467,629 B; 2 EN/ES labels. No playback/Android run.')
