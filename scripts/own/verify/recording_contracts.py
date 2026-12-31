"""Bind the actual Android capture entry points and pause/stop surfaces to finite model/test evidence."""
from pathlib import Path
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex/own'
def has(name,*pieces):
    body=(src/name).read_text()
    for p in pieces: assert p in body, (name,p)
    return body
annotate=has('annotate/AnnotateService.kt','FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE',
    'lease=RecordingLease.take(this)?:return leave()', 'override fun onStop() = stop(showReview=false)', 'private fun canListen()=!stopping&&!paused()&&!scopeChecking',
    'scopeChecking=true;stopMicrophone()', 'stills?.pause()', 'if(!matches)', 'if(canListen()){', 'words?.stop()', 'if(discarded)store.delete(open.id)',
    'pen?.present()!=true', 'if(captionEnabled)CAPTION_PIECE', 'if(made===open&&!stopping&&!paused()&&captionEnabled)pen?.caption(text)')
has('annotate/AnnotateActivity.kt','manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())','answer.resultCode != RESULT_OK || consent == null')
has('annotate/AnnotateStills.kt','collecting=false;generation++','display?.surface=null','if(!collecting||attachedGeneration!=epoch)return','generation==epoch','there.resize(w,h,density);there.surface=next.surface','fun close(save:Boolean=true')
has('annotate/AnnotatePen.kt','RecorderDock(context','RecordingHandle(context','out(sheet.ink==null)','if(told.paused())out(false)','if(show)View.VISIBLE else View.GONE')
has('annotate/AnnotateInk.kt','InkMotion.opacity','put("laser",true)','put("pin",it)','put("inkColor"','put("inkWidth"','postInvalidateDelayed(200)','clear visible' if False else 'Clear the visible canvas')
has('meeting/MeetingService.kt','lease=RecordingLease.take(this)?:return leave()','RecordingOverlay(this)','Hold.Person','while(discarding&&!finished)monitor.wait()','if(discard){runCatching{store.delete(id)}','!visible(this@MeetingService)')
has('recording/RecorderDock.kt','confirmingUntil>now','discard()','removeCallbacks(tick)')
has('recording/RecordingOverlay.kt','TYPE_APPLICATION_OVERLAY','FLAG_NOT_FOCUSABLE','Settings.canDrawOverlays','getInsetsIgnoringVisibility')
private=has('recording/RecordingLease.kt','file.channel.tryLock()','lock.release()')
assert 'performEditorAction' not in annotate and 'sendKeyEvent' not in annotate
print('Recording source guards: explicit consent, visibility and lease, scoped projection + pause epoch, microphone gate, confirmed discard, styled ink and local subtitle, persistent overlay and notification fallback.')
