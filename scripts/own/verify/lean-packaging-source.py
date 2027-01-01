#!/usr/bin/env python3
from pathlib import Path
import re
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main';g=(root/'android/app/build.gradle.kts').read_text();p=(src/'java/ly/anoma/hex/own/appearance/PackagedFonts.kt').read_text();manifest=(src/'assets/lean-data.tsv').read_text().splitlines();fonts=(src/'assets/optional-fonts.tsv').read_text().splitlines()
paths={r.split('\t')[1] for r in manifest};res={r.split('\t')[1] for r in fonts if r.startswith('resource\t')};smart={r.split('\t')[1] for r in fonts if r.startswith('smart\t')}
assert len(paths)==166 and len(res)==30 and len(smart)==8
assert set(p.stem for p in (src/'res/font').glob('*.ttf'))-res=={'font_google','inter_variable'}
assert not {'typing/never-suggest.tsv','tonette.tsv','models/own.txt','models/voices.txt'}&paths
assert not any(k.startswith('sounds/classic') or k=='sounds/signature/error.wav' for k in paths)
checks=[
 all(f'providers.gradleProperty("{key}").map(String::toBooleanStrict).orElse(false)' in g for key in ('ownLeanData','ownCompressNative','ownCompressDex')),
 'from(file("src/main/assets")) { exclude(leanPaths + leanSmart + "tonette.bin") }' in g,
 'from(soundAssets) { exclude(leanPaths) }' in g,
 'from(file("src/main/res")) { exclude(leanFonts.map { "font/$it.ttf" }) }' in g,
 'directory.resolve("$name.xml")' in g and '@font/font_google' in g,
 'sourceSets["main"].assets.setSrcDirs(listOf(leanAssets))' in g and 'sourceSets["main"].res.setSrcDirs(listOf(leanResources))' in g,
 'else dependsOn(prepareSpeechModel,prepareSmallSpeech,prepareDictationSounds,verifyInter,verifyTypingModels)' in g,
 'variant.packaging.jniLibs.useLegacyPackaging.set(true)' in g and 'variant.packaging.dex.useLegacyPackaging.set(true)' in g,
 'androidResources { noCompress += listOf("bin", "hextm", "valid", "capitals", "spellings", "wav") }' in g,
 'fontHeader{context.resources.openRawResource(id)}' in p,
 'if(bundled(context,id))Font.Builder(context.resources,id)' in p and 'pin(context,id)?.let{verified(context,it)}?.let{Font.Builder(it)}' in p,
 'Lean/compression candidate properties are for own packages only.' in g,
 not any(k in (root/'scripts/own/build.sh').read_text() for k in ('-PownLeanData','-PownCompressNative','-PownCompressDex')),
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
print(f'{len(checks)} source bindings; exact166 data paths+8 smart+30 resource fonts optional; both core fonts, safety list and default feedback kept; opt-in only. No Gradle/APK build.')
