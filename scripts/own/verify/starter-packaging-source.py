#!/usr/bin/env python3
from pathlib import Path
import ast,re,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];g=(root/'android/app/build.gradle.kts').read_text();settings=(root/'android/settings.gradle.kts').read_text();stage=(root/'scripts/own/starter/stage-native.py').read_text();verify=(root/'scripts/own/starter/verify-set.py').read_text();common=(root/'scripts/own/starter/stage_native_compat.py').read_text()
groups=ast.literal_eval(next(n.value for n in ast.parse(common).body if isinstance(n,ast.Assign) and n.targets[0].id=='GROUPS'))
assert set(groups)=={'speech_core','speech_extra','freya','voice','local_language','annotation'} and len(set(sum(groups.values(),())))==10
ns='{http://schemas.android.com/apk/distribution}';an='{http://schemas.android.com/apk/res/android}'
for group,libs in groups.items():
 module=root/'android/features'/group;text=(module/'build.gradle.kts').read_text();man=ET.parse(module/'src/main/AndroidManifest.xml').getroot()
 assert 'com.android.dynamic-feature' in text and f'"$it/{group}"' in text and 'implementation(project(":app"))' in text
 assert 'keepDebugSymbols += "**/*.so"' in text and 'create("own")' in text
 assert man.find(ns+'module').find(ns+'delivery').find(ns+'on-demand') is not None and man.find('application').attrib[an+'hasCode']=='false'
 assert man.find(ns+'module').find(ns+'fusing').attrib[ns+'include']=='false'
checks=[
 'providers.gradleProperty("ownFeatureStarter").orNull == "true"' in settings and 'id("com.android.dynamic-feature") version "8.10.1"' in settings,
 'Starter requires an exact normally verified full package native stage and revision.' in g,
 'dynamicFeatures += featureGroups.keys.map' in g,
 'language { enableSplit = false }; density { enableSplit = false }; abi { enableSplit = false }' in g,
 'packaging.jniLibs.excludes += featureGroups.values.flatten().map' in g,
 'Use the standard starter bundle/package-set workflow, never a base-only assembleOwn.' in g,
 'check(digest.digest().joinToString(""){"%02x".format(it)}==row["sha256"])' in g,
 'if (ownFeatureStarter.get()) dependsOn(verifyFeatureStage)' in g,
 'check-artifact' in stage and 'apksigner' in stage and 'aapt2' in stage and 'assert sha(apk)==before' in stage,
 'set(native)==all_names' in stage and 'sha(target)==h.hexdigest()' in stage,
 'len(apk_members)==7' in verify and 'Wrong or ambiguous signer' in verify and 'Wrong package/version' in verify,
 'native=={\'lib/arm64-v8a/\'+BASE}' in verify and 'Optional data remains bundled in starter' in verify,
 'resources.arsc\').compress_type==zipfile.ZIP_STORED' in verify,
 'Optional font binary remains in starter' in verify,
 'native=={\'lib/arm64-v8a/\'+n for n in GROUPS[group]}' in verify and 'Unexpected code or assets in native-only feature APK' in verify,
 "entry_sha(apk,lib)==row['sha256']" in verify,
 'set(verified)=={\'base\',*GROUPS}' in verify and 'certificateSha256' in verify,
 'manifestSha256' in verify and 'totalBytes' in verify and 'baseBytes' in verify,
 not any(x in (root/'scripts/own/publish.sh').read_text() for x in ['starter.apk','features.json']),
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
print(f'{len(checks)} actual source bindings, six real Gradle dynamic-feature module manifests/10 staged library identities. Standard bundletool artifact gate source only; no build/sign/install.')
