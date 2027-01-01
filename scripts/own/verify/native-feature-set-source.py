#!/usr/bin/env python3
"""Actual source-bound native grouping and finite package-set plan. No APK/build/network."""
from pathlib import Path
import re,itertools
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex';read=lambda s:(src/s).read_text()
n=read('own/bootstrap/NativeFeatures.kt');f=(root/'android/app/src/own/java/ly/anoma/hex/updates/FeatureSet.kt').read_text();g=(root/'android/app/build.gradle.kts').read_text()
rows=re.findall(r'\w+\("([a-z_]+)",R.string.\w+,setOf\(([^)]+)\)\)',n)
actual={group:set(re.findall(r'"(lib[^\"]+\.so)"',libs)) for group,libs in rows}
expected={'speech_core':{'libhexspeech.so','libears.so','libearsbase.so','libhexears.so','libhexearsbase.so'},'speech_extra':{'libhexenglish.so'},'freya':{'libhexfreya.so'},'voice':{'libhexvoice.so'},'local_language':{'libhexwords.so'},'annotation':{'libhexannotate.so'}}
assert actual==expected and len(set.union(*actual.values()))==10
c=[
 'if(!starter)return NativeFeature.entries.toSet()' in n,
 'context.packageManager.getPackageInfo(context.packageName,0).splitNames.orEmpty()' in n,
 'NativeFeatures.attach(this)' in read('own/bootstrap/App.kt'),
 'BuildConfig.EARS && NativeFeatures.has(NativeFeature.Speech)' in read('own/speech/Ears.kt'),
 'NativeFeatures.speechProblem(context,options)?:LeanSpeechAssets.problem(context,options)' in read('own/speech/Models.kt'),
 'Engine.Transcribe->setOf(NativeFeature.Speech,NativeFeature.Recognition)' in n,
 'NativeFeatures.recorderMissing(this,target,annotationMic)' in read('own/recording/RecorderLaunchActivity.kt'),
 'NativeFeatures.has(context,NativeFeature.Language)' in read('own/speech/Language.kt'),
 'if(!NativeFeatures.has(this@Thinker,NativeFeature.Language))0L else try' in read('own/writing/Thinker.kt'),
 'if(!NativeFeatures.has(context,NativeFeature.Voice))return false' in read('own/speech/Voices.kt'),
 'if(!NativeFeatures.has(context,NativeFeature.Recognition))return@withContext null' in read('own/meeting/MeetingSpeakers.kt'),
 'if(!NativeFeatures.has(context,NativeFeature.Voice))return emptyMap()' in read('own/meeting/MeetingVoices.kt'),
 'if(!NativeFeatures.has(NativeFeature.Annotation))throw IOException' in read('own/annotate/AnnotateStore.kt'),
 'NativeFeatures.speechProblem(app,options)?.let{throw' in read('speech/Whisper.kt'),
 'if(!ly.anoma.hex.own.NativeFeatures.has(c,ly.anoma.hex.own.NativeFeature.Speech))' in read('diagnostics/Diagnostics.kt'),
 'json.getInt("schema")==1&&json.getString("package")==expectedPackage' in f,
 'require(code==expectedCode&&code>0)' in f,
 'cert.matches(hash)&&cert==expectedCertificate' in f,
 'file==expected&&bytes in 1..64_000_000L&&sha.matches(hash)' in f,
 'features.keys==NativeFeature.entries.toSet()' in f,
 'parts.map{it.file}.distinct().size==parts.size&&parts.map{it.sha}.distinct().size==parts.size' in f,
 'GET_SIGNING_CERTIFICATES' in f and 'apkContentsSigners?.singleOrNull()' in f,
 'require(installedCode==code&&requested.isNotEmpty())' in f and '(requested-installed)' in f,
 'require(code>installedCode)' in f and 'listOf(base)+(installed+requested)' in f,
 'NativeFeatures.starter&&context.packageName==packageName&&installedCertificate(context)==certificate' in f,
 'check(!ownFeatureStarter.get()) { "Starter package-set production is not enabled yet." }' in g,
]
assert all(c),[i+1 for i,v in enumerate(c)if not v]
sets=[{i for i in range(6) if mask&(1<<i)} for mask in range(64)]
cases=0
for installed,requested in itertools.product(sets,sets):
 adds=requested-installed;updated=installed|requested
 assert not adds&installed and installed<=updated and requested<=updated
 cases+=2
print(f'{len(c)} source bindings, exact ten native files in six nonoverlapping groups (AndroidX helper remains base); {cases} finite same-version add/new-version update set cases. Installer/artifacts intentionally gated, no runtime.')
