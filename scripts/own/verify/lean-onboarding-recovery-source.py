#!/usr/bin/env python3
from pathlib import Path
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex';main=(src/'MainActivity.kt').read_text();home=(src/'HexSettings.kt').read_text();recovery=(src/'own/settings/LeanRecoveryCard.kt').read_text();model=(src/'own/settings/ModelPage.kt').read_text()
checks=[
 'val ready get() = mic && enabled && chosen' in main and 'Next.Microphone, Next.MicrophoneSettings -> ask()' in main,
 'if (!lean&&setup.ready && !wasReady) { delay(800); go(2) }' in main,
 'if(!ly.anoma.hex.own.LeanBootstrap.enabled)download()' in main,
 'if(!lean){\n                                ModelRow(model, rowAction)' in main,
 'else if(lean&&modelPicker)ly.anoma.hex.own.ModelPage { modelPicker=false }' in main,
 'BackHandler(lean&&page==1&&modelPicker){modelPicker=false}' in main,
 'verticalScroll(if(lean&&modelPicker&&page==1)modelScroll else setupScroll)' in main,
 'val route=ly.anoma.hex.own.speechRoute(speechPrefs)' in main,
 'ly.anoma.hex.own.OneModel.next(context,ly.anoma.hex.own.Task.Dictation)' in main,
 'val take = { id: String -> OneModel.take(context, Task.Dictation, id) }' in model,
 'if(lean)Detail(stringResource(R.string.lean_setup_download_later))' in main,
 'Next.Try -> go(2)' in main and 'BackHandler(page == 1 && setup.ready) { go(3) }' in main,
 'if(phase==SpeechPhase.Idle)ly.anoma.hex.own.LeanRecoveryCard' in home,
 'if(!LeanBootstrap.enabled)return' in recovery and 'withContext(Dispatchers.IO)' in recovery,
 'LeanTyping.missing(context).isNotEmpty()' in recovery and 'Page.Writing' in recovery,
 'Voices.choice(context,language)!=null&&Voices.picked(context,language)==null' in recovery,
 '!PackagedFonts.available(context,font)' in recovery and 'missingLegacySmartBytes' in recovery,
 'speech.dictationSounds&&!LeanCues.available(context,speech.soundSet)' in recovery,
 '!TonetteAssets.readyForBankless(context)' in recovery,
 'NativeFeatures.requiredSpeech(context,speech.options(null)).any' in recovery and 'Page.VoiceModels in result.orEmpty()&&!NativeFeatures.has(context,NativeFeature.Voice)' in recovery,
 'if(pages.isEmpty())return' in recovery and 'if(page==Page.Appearance)fonts()else open(page)' in recovery,
 'Page.Updates -> { Updates.SettingsCard(); Updates.ComponentsCard() }' in home,
 'if(lean&&modelPicker&&page==1)' in main,
 not any(x in recovery for x in ('download(','installGroup(','choose(','setString(','putString(','clear()','delete(')),
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
for loc in ('values','values-es'):assert {'lean_setup_download_later','lean_recovery_title','lean_recovery_note'}<={x.get('name') for x in ET.parse(root/f'android/app/src/main/res/{loc}/strings.xml').getroot()}
print(len(checks),'source bindings and 3 EN/ES labels; no automatic transfer, startup lockout, Android build or network.')
