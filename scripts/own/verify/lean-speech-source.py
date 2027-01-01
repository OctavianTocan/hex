#!/usr/bin/env python3
from pathlib import Path
import re,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex'
read=lambda p:(src/p).read_text()
gradle=(root/'android/app/build.gradle.kts').read_text();speech=read('own/speech/LeanSpeechAssets.kt');store=read('speech/ModelStore.kt');ears=read('own/speech/Ears.kt');freya=read('own/speech/Freya.kt');whisper=read('speech/Whisper.kt');models=read('own/speech/Models.kt');task=read('own/speech/OneModel.kt');ui=read('own/settings/LeanSpeechReadiness.kt')
expected={'whisper-tiny.bin':32152673,'tinyasr/silero_vad.onnx.gz.bin':1936861,'tinyasr/tinylid.bin.gz.bin':3877996,'ears/firered-vad.gguf':2368640,'freya/pieces.model':15934,'freya/language.tlm':1881486}
rows=re.findall(r'Asset\(R.string.(\w+),"([^\"]+)","bootstrap-[^\"]+",(\d+)L,"([a-f0-9]{64})","([^\"]+)"',speech)
assert {p:int(n) for _,p,n,_,_ in rows}==expected
for name,p,n,sha,url in rows:
 assert sha in gradle and url.rsplit('/',1)[1] in gradle
for rev in re.findall(r'/resolve/([a-f0-9]{40})',speech):assert rev in gradle
checks=[
 'if(bundled(context))context.assets.open(path)else store.verified(context)?.inputStream()' in speech,
 'if(bundled(context))null else store.verified(context)' in speech,
 'wifiFirst=true,resumeInForeground=true' in speech and 'val store=ModelStore(' in speech,
 'if(running||waiting||context.noBackupFilesDir.usableSpace<=size+8_000_000L)return false' in store,
 'digest.digest().joinToString(""){"%02x".format(it)}!=hash' in store and 'output.fd.sync()' in store,
 'Files.move(file.toPath(),path(context).toPath(),StandardCopyOption.ATOMIC_MOVE' in store,
 'LeanSpeechAssets.tiny.bundled(context)' in ears and 'LeanSpeechAssets.tiny.local(context)?:return 0L' in ears,
 'unpacked(LeanSpeechAssets.lid)' in ears and 'LeanSpeechAssets.fire.open(context)' in ears and 'unpacked(LeanSpeechAssets.silero)' in ears,
 'LeanSpeechAssets.tiny.local(app)?.absolutePath?:return false' in whisper and 'loaded = if (handle != 0L) path ?: "" else null' in whisper,
 'asset.local(context)?.path?.encodeToByteArray()?:throw IOException' in freya,
 'model?.engine==Engine.Freya->listOf(pieces,language)' in speech and 'model?.engine==Engine.Blood->listOf(silero,lid)' in speech,
 'model!=null&&Ears.runs(context,model.id)->listOf(silero,fire)' in speech,
 'if (options.modelId.isEmpty()) return NativeFeatures.speechProblem(context,options)?:LeanSpeechAssets.problem(context,options)' in models,
 'problem(context,options)?.let { throw SpeechUnavailable(it) }\n        if (options.modelId.isEmpty()) return options' in models,
 'Models.resolve(context,options)' in read('speech/MicCapture.kt'),
 'LeanSpeechAssets.requiredDownloads(context,id)' in task and 'if(!LeanSpeechAssets.isDependency(file))super.delete(context,file)' in task,
 'snapshot.all{it in chosen(context)&&it.retain(context)}' in speech,
 'it.store.verified(context)!=null' in speech,
 'dependencies=LeanSpeechAssets.needs(context,chosen).filterNot{it.bundled(context)}' in ui,
 'Action(stringResource(R.string.model_download)){asset.store.download(context)}' in ui,
 'dependencies.forEach{it.store.refresh(context)}' in ui and 'Downloading(asset.store,state,name)' in ui,
 'LeanSpeechReadiness()' in read('MainActivity.kt') and 'LeanSpeechReadiness()' in read('own/settings/ModelPage.kt'),
 'builtIn = dictation.used.startsWith("Whisper Tiny")' in read('MainActivity.kt'),
 'if(Models.problem(this,options)!=null)return emptyList()' in read('SpeechRecognizerService.kt'),
 'FireRedVAD by FireRedTeam, Apache License 2.0' in (root/'android/app/src/main/assets/licenses/credits.txt').read_text(),
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
for locale in ('values','values-es'):
 names={n.get('name') for n in ET.parse(root/f'android/app/src/main/res/{locale}/strings.xml').getroot()}
 assert {name for name,*_ in rows}|{'lean_speech_missing','lean_speech_no_fallback','lean_speech_connection','lean_speech_space','lean_speech_stopped'}<=names
print(f'{len(checks)} source bindings, six exact pinned existing speech assets / {sum(expected.values()):,} raw bytes, 11 EN/ES labels. No model content download or Android runtime.')
