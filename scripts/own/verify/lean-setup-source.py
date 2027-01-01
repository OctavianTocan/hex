#!/usr/bin/env python3
from pathlib import Path
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex';read=lambda s:(src/s).read_text()
u=read('own/settings/LeanSetupChoices.kt');r=read('own/settings/LeanTypingReadiness.kt');t=read('own/prediction/LeanTyping.kt');main=read('MainActivity.kt');f=(root/'android/app/src/own/java/ly/anoma/hex/updates/FeatureSet.kt').read_text()
checks=[
 'if(!LeanBootstrap.enabled){LeanTypingReadiness();return}' in u,
 'typing.layout=null;revision++' in u and 'typing.layout=layout;revision++' in u,
 'Spoken.available(typing.arabicLayout,typing.koreanLayout)' in u,
 'if(effective==null)ly.anoma.hex.Entry' in u and 'R.string.no_prediction_layout' in u,
 'TwoLanguages.choose(context,"")' in u and 'TwoLanguages.choose(context,"none")' in u and 'TwoLanguages.choose(context,language)' in u,
 'speech.language=null' in u and 'speech.language=language' in u and 'DictationLanguage.entries' in u,
 'key(revision){LeanTypingReadiness()}' in u,
 '(actualSpeech.layout?:Spoken.English).label' in u,
 'val layout=TypingPreferences(context).pinnedLayout?:speech.spoken.layout?:ly.anoma.hex.speech.Spoken.English' in t,
 'if(languages.isEmpty()&&layout.hasModel){add("dictionary-${layout.layoutCode}");add("shared-swipe")}' in t,
 'if(!lean){' in main and 'SetupRow(stringResource(R.string.setup_language)' in main and 'LeanSetupChoices()' in main,
 'absent to absent.sumOf{if(V3AssetTransfer.available)V3AssetTransfer.missingBytes(context,it)else LeanData.missingBytes(context,it)}' in r,
 'R.string.lean_typing_required_size' in r,
 'val enabled get()=ly.anoma.hex.BuildConfig.OWN_LEAN_DATA' in read('own/prediction/LeanBootstrap.kt') and 'if(!ly.anoma.hex.own.LeanBootstrap.enabled)download()' in main,
 'names.all{name->NativeFeature.entries.any{it.split==name}}' in f,
 'return update(installed,installedGroups(context))' in f and 'return additions(installed,installedGroups(context),requested)' in f,
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
for loc in ('values','values-es'):
 names={n.get('name') for n in ET.parse(root/f'android/app/src/main/res/{loc}/strings.xml').getroot()};assert {'lean_setup_primary','lean_typing_required_size'}<=names
print(f'{len(checks)} source bindings, 2 EN/ES strings; starter choice/extra unknown split guard, no runtime or network.')
