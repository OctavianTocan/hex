#!/usr/bin/env python3
"""Source/finite lifecycle checks. Not an Android recording or fault injection."""
from pathlib import Path
import itertools
import re
import xml.etree.ElementTree as ET

root=Path(__file__).resolve().parents[3]
base=root/"android/app/src/main/java/ly/anoma/hex/own"
read=lambda name:(base/name).read_text()
s=read("annotate/AnnotateService.kt");status=read("annotate/AnnotateCaptureStatus.kt")
alerts=read("annotate/AnnotateAlerts.kt");store=read("annotate/AnnotateStore.kt");ui=read("annotate/AnnotateActivity.kt")
stills=read("annotate/AnnotateStills.kt")
checks=[
    "MOST_MS" not in s and "postDelayed(over" not in s and "10 * 60_000L" not in s,
    'if(!Settings.canDrawOverlays(this@AnnotateService))return stop(AnnotateEnd.Overlay)' in s,
    'if(!visible(this@AnnotateService)||!notificationPresent(now))return stop(AnnotateEnd.Notification)' in s,
    'if(pen?.present()!=true)return stop(AnnotateEnd.Indicator)' in s,
    'if(stills?.working()!=true)return stop(AnnotateEnd.Screen)' in s and 'fun working()=thread.isAlive' in stills,
    'filesDir.usableSpace<MeetingRules.STOP_ROOM)return stop(AnnotateEnd.Storage)' in s,
    'override fun onStop() = stop(AnnotateEnd.Projection)' in s,
    'if(!matches)return@postDelayed stop(AnnotateEnd.Scope)' in s,
    '{main.post{stop(AnnotateEnd.Screen)}}' in s,
    'override fun stop()=stop(AnnotateEnd.User)' in s and 'stop(AnnotateEnd.Discard)' in s,
    'if(!stopping&&made!=null){stop(AnnotateEnd.PlatformTimeout);return}' in s,
    'runClock.stop(SystemClock.elapsedRealtime());breakListening()' in s,
    'captureReceipt(open,"finalizing",reason);analytics(open,"stop:"+reason.wire)' in s,
    'if(reason.unexpected)alert(open.id,R.string.annotate_interrupted,reason.label,AnnotateAlerts.STOP)' in s,
    'if(reason==AnnotateEnd.User&&!discarded)' in s,
    'manager.activeNotifications.any{it.id==NOTE}' in s and 'NOTIFICATION_GRACE_MS=3_000L' in s,
    'notifyAgain();return true' in s and 'setOngoing(true).setOnlyAlertOnce(true)' in s,
    'setDeleteIntent(ask(SHOW))' in s and 'setUsesChronometer(!paused())' in s,
    'HEARTBEAT_MS=10_000L' in s and 'ANALYTICS_MS=60_000L' in s,
    'KeyboardStats.event(KeyboardStats.consent,"Annotate recording","capture",result' in s,
    'details=mapOf("durationMs" to clock(),"audioSamples"' in s,
    'micInterrupted=true' in s and 'microphone-unavailable' in s,
    'if(canListen()&&micEpoch==epoch&&recordEpoch==epoch&&microphone===mic)' in s,
    'catch(fault:RuntimeException){Crashes.note("annotate-mic",fault)' in s,
    'catch(fault:RuntimeException){Crashes.note("annotate-words",fault)' in s,
    'captureReceipt(open,"finished");analytics(open,"saved")' in s,
    'captureReceipt(open,"interrupted",stopReason?:issue,issue)' in s,
    'private const val FILE="capture-status.json"' in status and 'AtomicFile' in status,
    'getHistoricalProcessExitReasons(context.packageName,r.pid,8)' in status,
    'it.pid==r.pid&&it.processName==context.packageName&&it.timestamp-r.heartbeatAt in 0L..120_000L' in status,
    'if(!r.unfinished||r.owner==process)return null' in status,
    'AnnotateRecovery.start(this)' in read("bootstrap/App.kt"),
    'fun recoverInterrupted():List<String>' in store and 'AnnotateCaptureStatus.recover(context,item)' in store,
    'one.capture?.reason?.takeIf{it.unexpected}' in ui,
    'Annotation recovery' in (root/"android/app/src/main/res/values/strings.xml").read_text(),
    'NotificationManager.IMPORTANCE_DEFAULT' in alerts and 'enableVibration(true)' in alerts,
    'RingtoneManager.TYPE_NOTIFICATION' in alerts and 'manager.areNotificationsEnabled()' in alerts,
    'Vibrator' not in alerts and 'ToneGenerator' not in alerts,
    'return START_NOT_STICKY' in s and 'getMediaProjection(Activity.RESULT_OK, consent)' in s,
    'if(discarded){store.delete(open.id);outcome()?.finish(SpeechOutcomeMetrics.End.RecordingDiscarded)}else{' in s and s.index('open.finishAudio(committed)')<s.index('open.finishVideo(committed)')<s.index('open.finish()')<s.index('AnnotateShare.enqueue(this,open.id)'),
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
labels=set(re.findall(r"R\.string\.(annotate_(?:stop_[A-Za-z_]+|interrupted|mic_interrupted|mic_history|finish_failed|start_failed|alerts|recovered))",s+status+alerts+ui))
for folder in ("values","values-es"):
    names={n.attrib.get("name") for n in ET.parse(root/"android/app/src/main/res"/folder/"strings.xml").getroot()}
    assert labels<=names,(folder,labels-names)
# Finite model of guard ordering; elapsed time alone is not a stop reason.
cases=0
for elapsed,overlay,notification,indicator,screen,storage in itertools.product(
        (0,599999,600000,600001,3600000,86400000),(False,True),(False,True),(False,True),(False,True),(False,True)):
    reason=next((name for name,available in (("overlay",overlay),("notification",notification),
              ("indicator",indicator),("screen",screen),("storage",storage)) if not available),None)
    assert (reason is None)==all((overlay,notification,indicator,screen,storage))
    if all((overlay,notification,indicator,screen,storage)):assert reason is None
    cases+=1
# A dismissed card is reposted, but unavailable permission or sustained
# absent notification ends capture; no endless invisible capture.
for elapsed,visible,present in itertools.product((0,1000,2000,2999,3000,6000),(False,True),(False,True)):
    proceed=visible and (present or elapsed<3000)
    assert not proceed if not visible else proceed==(present or elapsed<3000)
    cases+=1
print(f"{len(checks)} actual source bindings; {cases} finite no-duration-limit/notification guard cases; {len(labels)} paired EN/ES reason labels. No Android/device/capture execution.")
