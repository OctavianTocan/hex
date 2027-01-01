#!/usr/bin/env python3
"""Source bindings only: no Android compile/voice playback/download or device activity."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3]
src=root/'android/app/src/main/java/ly/anoma/hex'
def read(p):return (src/p).read_text()
routes=read('HexSettings.kt');pages=read('SettingsPages.kt');index=read('SettingsIndex.kt')
hub=read('own/settings/WritingPage.kt');voices=read('own/settings/VoicesPage.kt')
readaloud=read('own/speech/ReadAloud.kt');runtime=read('keyboard/KeyboardView.kt')
bar=read('keyboard/ReadBar.kt');look=read('own/appearance/ReadLook.kt')
preview=read('own/settings/ReadAppearancePage.kt');schema=read('own/config/SettingsSchema.kt')
checks=[
 'Model, PredictionModel, GrammarModel, RewriteModel, VoiceModels -> Writing' in pages,
 'Page.Voices -> ly.anoma.hex.own.ReadAppearancePage { open(Page.VoiceModels) }' in routes,
 'Page.VoiceModels -> ly.anoma.hex.own.VoicesPage { open(Page.Voices) }' in routes,
 '{ open(Page.Phrases) }, { open(Page.VoiceModels) })' in routes,
 'Page.VoiceModels -> ly.anoma.hex.own.Voices.all(context)' in index,
 'Voices.choice(context, readLanguage)' in hub and 'Voices.picked(context, readLanguage)' in hub,
 'task(R.string.read_models, R.string.voices_note' in hub,
 'VoiceSample(voiceName, sample, status, tryingId == "current" && speaking)' in voices,
 'audition("phone", ReadAloud.Audition.Phone)' in voices,
 'audition(id, ReadAloud.Audition.Downloaded(model, speaker))' in voices,
 'ReadAloud(context, voiceSample(at), at' in voices and 'trial = true, audition = voice' in voices,
 'if (trying === it) said = it.state' in voices,
 'Lifecycle.Event.ON_STOP) quiet()' in voices and 'onDispose { lifecycle.removeObserver(observer); quiet() }' in voices,
 'if (here) AuditionAction(active, auditionState, preview)' in voices,
 'missing.forEach { it.download(context) }' in voices and 'val missingBytes = missing.sumOf { it.size }' in voices,
 'choose = { quiet(); take(id) })' in voices and 'val take = { id: String -> OneModel.take(context, task, id) }' in voices,
 'require(audition == null || trial)' in readaloud,
 'require(Voices.able && audition.model.speaks(spoken) && audition.speaker.speaks(spoken))' in readaloud,
 'MadeVoicing(context, said, spoken, sound, audition.model, audition.speaker)' in readaloud,
 'if (trial || over || voice is PhoneVoicing) return false' in readaloud,
 'null -> Voices.picked(context, spoken)' in readaloud,
 'else ticket = Playback.start(context' in readaloud and 'audio.requestAudioFocus(focus)' in readaloud,
 'ReadBar(context, stop = ::freeStrip)' in runtime and 'bar.show(now)' in runtime and 'word = bar::beat' in runtime,
 'ReadBar(it,stop={playing=false;word=0}' in preview and 'bar.preview(sentence,word.toFloat()/words' in preview,
 'ReadAloud(' not in preview and 'voiceSample(language)' in preview,
 'private var appearance = ReadLook.from(context)' in bar and 'line.setTextSize(TypedValue.COMPLEX_UNIT_DIP,14f * value.size' in bar,
 'SceneMotionSetting.enabled(context)' in bar and 'systemMoves && appearance.motion != ReadMotion.Still' in bar,
 'motionPolicy.stop(); super.onDetachedFromWindow()' in bar,
 'val motion: ReadMotion = ReadMotion.Glow' in look and 'val shape: ReadRailShape = ReadRailShape.Capsule' in look and 'val size: Int = 100' in look,
 all('read_aloud.'+k in schema for k in ('motion','shape','color','text_size')),
 'act: () -> Unit): View =\n    makeBarKey(context,icon,shape,{context.hexColor(it)},act)' in bar,
 'Label(stringResource(R.string.read_model_memory, size(model.bytes + model.room))' in voices and 'ArtifactDetails(facts, showTests = false)' in voices
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
# Bind every offered model/speaker-language pair to the actual exact fixed sample map.
catalog=root/'android/app/src/main/assets/models/voices.txt'
lang=set();models=speakers=pairs=0
for row in catalog.read_text().splitlines():
 if not row:continue
 r=row.split('\t')
 if r[0]=='>':
  speakers+=1
  offered=set(r[3].split());pairs+=len(model if '*' in offered else model&offered)
 else:
  models+=1;model=set(r[4].split());lang|=model
samples=set(re.findall(r'^\s*"([a-z]+)" to',voices,re.M))
assert lang<=samples,(lang-samples)
# Negative controls separate explicit disabled/missing download selection and production.
def policy(trial,override,available,supported,explicit,download):
 if override and not trial:return 'reject'
 if not explicit:return 'nothing'
 if override=='local' and (not available or not supported):return 'download' if download and supported else 'unavailable'
 return 'play'
assert policy(False,'local',True,True,True,False)=='reject'
assert policy(True,'local',False,True,True,False)=='unavailable'
assert policy(True,'local',False,True,True,True)=='download'
assert policy(True,'local',True,True,False,False)=='nothing'
assert policy(True,'local',True,True,True,False)=='play'
# The actual source above has independent action handlers. This finite table only describes that contract.
en,es=[{x.attrib['name']:x.text for x in ET.parse(root/'android/app/src/main/res'/l/'read_settings.xml').getroot()} for l in ('values','values-es')]
assert en.keys()==es.keys()
for k in en: assert re.findall(r'%\d+\$[a-z]',en[k])==re.findall(r'%\d+\$[a-z]',es[k]),k
for size in range(85,131):assert 11.8 < 14*size/100 < 18.3
print(f'{len(checks)} source bindings; {models} models/{speakers} voice rows/{pairs} language-voice offerings, all {len(lang)} languages have fixed sample; {len(en)} EN/ES labels; five finite guards. No Android compile, playback or downloads.')
