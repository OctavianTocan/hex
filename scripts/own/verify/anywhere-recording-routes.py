#!/usr/bin/env python3
"""Bind named source paths for explicit recorder launch and detached result; not a native grant/capture proof."""
from pathlib import Path
root=Path(__file__).resolve().parents[3]/'android/app/src/main'
base=root/'java/ly/anoma/hex'

def check(launch,menu,service,result,ime,manifest):
    assert 'RecorderLauncher.intent(this,RecorderLauncher.Kind.Dictate,true)' in menu
    assert 'RecorderLauncher.intent(this,RecorderLauncher.Kind.Meeting,true)' in menu
    assert 'RecorderLauncher.intent(this,RecorderLauncher.Kind.Annotate,true)' in menu
    assert 'AnywhereScratchpad' not in menu+manifest and 'EditText' not in launch+service+result
    assert 'android:exported="false" android:foregroundServiceType="microphone|shortService"' in manifest
    assert 'Lifecycle.State.RESUMED)&&ready' in launch and 'FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY==0' in launch
    assert 'asking=true;permission.launch(wanted.toTypedArray());return' in launch
    assert 'manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())' in launch
    assert 'result.resultCode!=RESULT_OK||result.data==null' in launch
    assert 'val grant=projection' in launch and 'projection=null;startAnnotation(grant)' in launch
    assert 'startForegroundService(RecordingOutcomes.offer(this,Intent(this,MeetingService::class.java).setAction(MeetingService.START)))' in launch
    assert 'startForegroundService(Intent(this,AnywhereDictationService::class.java).setAction(AnywhereDictationService.START))' in launch
    assert 'startTypedForeground(NOTE,note(false),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)' in service
    assert service.index('if(!dock.open())')<service.index('capture.start(options')
    assert 'RecordingLease.take(this)' in service and 'copy(mayLearn=false,learnFixes=false,nearby={emptyList()})' in service
    assert 'lease?.close();lease=null' in service and 'FOREGROUND_SERVICE_TYPE_SHORT_SERVICE' in service
    assert 'setPrimaryClip' not in service and result.count('setPrimaryClip')==1
    assert 'fun copy(){' in result and result.index('fun copy(){')<result.index('setPrimaryClip')
    assert 'if(!active||locked()||AnywhereLink.focused?.anywhereProtected()==true)return' in result
    assert 'val valid=postAccepts(take)&&take.start==engine.selectionStart&&take.end==engine.selectionEnd' in ime
    assert 'field.takes(spokenIn, currentInputConnection != null, engine.secure)' in ime
    assert 'copy(anywhereOrigin=fromAnywhere&&command==null,' in ime and 'fromAnywhere:Boolean=options.anywhereOrigin' in ime
    assert 'if(capture.keepReview(what,raw,safeOptions)||fromAnywhere&&AnywhereService.recover(what,raw))' in ime
    assert 'val safeOptions=options.copy(measurement=null)' in ime and 'else {recovery.keep(what,raw,safeOptions,field.appOf(spokenIn))' in ime

args=[(base/'own/recording/RecorderLaunchActivity.kt').read_text(),(base/'own/anywhere/AnywhereService.kt').read_text(),
      (base/'own/anywhere/AnywhereDictationService.kt').read_text(),(base/'own/anywhere/AnywhereSpeechResult.kt').read_text(),
      (base/'keyboard/HexKeyboard.kt').read_text(),(root/'AndroidManifest.xml').read_text()]
check(*args)
for i,old,new in [(0,'result.resultCode!=RESULT_OK||result.data==null','false'),(1,'RecorderLauncher.intent(this,RecorderLauncher.Kind.Dictate,true)','Intent(this,AnywhereScratchpadActivity::class.java)'),(2,'if(!dock.open())','if(false)'),(3,'if(!active||locked()||AnywhereLink.focused?.anywhereProtected()==true)return','if(!active)return'),(4,'field.takes(spokenIn, currentInputConnection != null, engine.secure)','true')]:
    wrong=args.copy();assert old in wrong[i];wrong[i]=wrong[i].replace(old,new)
    try:check(*wrong)
    except (AssertionError,ValueError):pass
    else:raise AssertionError('unsafe route mutation escaped')
print('Explicit direct route, fresh native permission/consent, bounded no-editor result + user-only copy, original editor checks, five negative controls. Actual Android route and rendering separate.')
