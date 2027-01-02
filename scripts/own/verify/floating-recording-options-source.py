#!/usr/bin/env python3
"""Actual capture guards and production preview bindings; no microphone simulation in production."""
from pathlib import Path
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex'
read=lambda name:(src/name).read_text()
dictation=read('keyboard/FloatingDictation.kt');surface=read('keyboard/FloatingSurface.kt');voice=read('keyboard/FloatingVoiceHold.kt');preview=read('keyboard/FloatingGesturePreviewHost.kt')
dock=read('own/recording/RecorderDock.kt');meter=read('own/recording/RecorderMeter.kt');rp=read('own/recording/RecorderPreviewHost.kt');meeting=read('own/meeting/MeetingService.kt');audio=read('own/audio/AudioAttachmentService.kt');annotate=read('own/annotate/AnnotateService.kt')
checks=[
 'FloatingStartGesture.Move' in read('own/motion/Moves.kt'),
 'if(mode==FloatingStartGesture.Move||' in voice,
 'state=State.Starting;return true' in voice and 'state=if(accepted)State.Recording else State.Rejected' in voice,
 'at-began<wait&&hypot(x-x0,y-y0)>slop.coerceAtLeast(1)' in voice,
 'armed=style==FloatingStartGesture.SlideCancel&&(x-x0)*direction>=cancelDistance.coerceAtLeast(1)' in voice,
 'State.Recording->if(armed)Release.Cancel else Release.Finish' in voice,
 'State.Pending->if(at-began<wait)Release.Tap else Release.None' in voice,
 'if(!owns()||phase!=SpeechPhase.Idle){voiceHold.started(false);return}' in dictation,
 'voiceHold.started(ime.beginSpeech())' in dictation and 'allowStart=!up' in dictation,
 'FloatingVoiceHold.Release.Finish->if(canFinish())ime.finishSpeech()' in dictation and 'FloatingVoiceHold.Release.Cancel->if(canFinish())ime.cancelSpeech()' in dictation,
 'if(switched&&!(phase==SpeechPhase.Idle&&next!=SpeechPhase.Idle&&voiceHold.inFlight))cancelGesture()' in dictation,
 'if(!owns()' in dictation.replace('if (!owns()', 'if(!owns()') and 'voiceHold.clear();content.heldCue(null)' in dictation,
 'if(act!=null&&retainedMic)' in surface and 'act.touch(mic,event,true)' in surface,
 'holdCue.visibility=if(shown)View.VISIBLE else View.GONE;label.visibility=if(shown)View.INVISIBLE else View.VISIBLE' in surface,
 'retainedMic=false;heldCue(null)' in surface,
 'FloatingSurface(context,FloatingSurface.Actions(' in preview and 'FloatingVoiceHold()' in preview and 'FloatingDrag()' in preview,
 'ime.' not in preview and 'MediaProjection' not in preview and 'AudioRecord' not in preview and 'startService' not in preview,
 'saved.getString("style",null)}?:RecorderStyle.Classic' in read('own/recording/RecorderLook.kt'),
 'style==RecorderStyle.Signal&&!expanded&&!paused()&&hasLevel' in dock,
 'semanticIndicator==null&&SceneMotionSetting.enabled(context)' in dock,
 'val actual=level()?.takeIf{it.isFinite()&&it in 0f..1f}' in dock,
 'history.fill(0f)' in dock and 'removeCallbacks(meterTick)' in dock,
 'if(icon!=null)' in dock and 'if(expanded)RecorderLook.EXPANDED else RecorderLook(context).width' in dock,
 'synchronized(monitor){if(control.open&&boundary.epoch==ticket)meter.accepted(block,n)}' in meeting,
 'if(next.open!=control.open||next.stopping)meter.clear()' in meeting,
 'if(canListen()&&micEpoch==epoch&&recordEpoch==epoch&&microphone===mic)' in annotate and 'meter.accepted(block,n)' in annotate,
 'private fun breakListening(){micEpoch++;meter.clear();stopMicrophone();monitor.notifyAll()}' in annotate,
 'override fun level()=if(canListen())meter.current()else null' in annotate,
 'if(finishing||clock?.state!=CaptureClock.State.Recording)null else runCatching{recorder?.maxAmplitude' in audio,
 'SystemClock.elapsedRealtime()-moment in 0L..300L' in meter and 'File(' not in meter and 'KeyboardStats' not in meter,
 'RecorderDock(context' in rp and 'MediaRecorder' not in rp and 'AudioRecord' not in rp and 'startService' not in rp,
 'RecorderPreviewHost(context)' in read('own/recording/RecorderLookRows.kt') and 'FloatingGesturePreviewHost(context)' in read('own/motion/MotionPage.kt'),
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
for lang in ('values','values-es'):
 for f in ('recording_dock.xml','floating_gestures.xml'):
  x=ET.parse(root/f'android/app/src/main/res/{lang}/{f}').getroot();assert len({k.attrib['name'] for k in x})==len(x)
print(f'{len(checks)} actual app source bindings. Real waveform uses accepted live levels only; synthetic previews use same surfaces; actual Android gesture/capture playback remains separate.')
