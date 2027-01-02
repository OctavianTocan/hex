"""Bind the actual Android capture entry points and pause/stop surfaces to finite model/test evidence."""
from pathlib import Path
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex/own'
def has(name,*pieces):
    body=(src/name).read_text()
    for p in pieces: assert p in body, (name,p)
    return body
annotate=has('annotate/AnnotateService.kt','captureTypes(!muted)','captureTypes(false)','(if(withMic)ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)',
    'lease=RecordingLease.take(this)?:run{startupFailure();return leave()}', 'override fun onStop() = stop(AnnotateEnd.Projection)',
    'private fun canListen()=!muted&&!voiceBroken&&!stopping&&!paused()&&!scopeChecking&&micPermission(this)',
    'scopeChecking=true;breakListening()', 'stills?.pause()', 'if(!matches)',
    'if(canListen()&&micEpoch==epoch&&recordEpoch==epoch&&microphone===mic)', 'words?.stop()', 'if(discarded){store.delete(open.id);outcome()?.finish',
    'pen?.present()!=true', 'if(captionEnabled)CAPTION_PIECE', '!muted&&captionEnabled&&synchronized(monitor){micEpoch==epoch}',
    'private fun breakListening(){micEpoch++;meter.clear();stopMicrophone();monitor.notifyAll()}',
    'muted=true;breakListening()', 'startTypedForeground(NOTE,note(),captureTypes(true))',
    'if(canListen()&&micEpoch==epoch)runCatching{MeetingWords.listen()}',
    'open.openAudioSpan(from,Models.name(this))','open.closeAudioSpan(written)',
    'done=maxOf(done,span.from)','MeetingRules.cut(done,span.to,span.closed,piece)',
    'val voice=recognizer?:MeetingWords(this)','if(!muted&&!micPermission(this@AnnotateService))mute(unavailable=true)')
has('recording/RecorderLaunchActivity.kt','manager.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())',
    'result.resultCode!=RESULT_OK||result.data==null','if(needsMic(target))add(Manifest.permission.RECORD_AUDIO)',
    'target!=RecorderLauncher.Kind.Annotate||annotationMic','putExtra(AnnotateService.MIC_MUTED,!annotationMic)')
has('annotate/AnnotateMicActivity.kt','ActivityResultContracts.RequestPermission()','Lifecycle.State.RESUMED','AnnotateLink.unmuteFromVisible(id!!)')
has('annotate/AnnotateLink.kt','now.id!=id||now.writing||!now.micMuted','enableMic?.takeIf{it.first==id}')
has('annotate/AnnotateStore.kt','if(spans==null)return@synchronized if(committed>0)listOf(AudioRange(0,committed,ending))',
    'all.put("model",JSONObject.NULL)','if(available==0L&&sound.isFile&&sound.length()<=MeetingRules.HEADER)sound.delete()')
has('annotate/AnnotateStills.kt','collecting=false;generation++','display?.surface=null','if(!collecting||attachedGeneration!=epoch)return','if(!collecting||generation!=epoch)return','there.resize(w,h,density);there.surface=output','fun close(save:Boolean=true','(!closing&&(!collecting||generation!=epoch))','if(save&&wasCollecting&&attachedGeneration==epoch&&!drawing)','next.setOnImageAvailableListener','StillBudget.allowed(t,reason,count,bytes)','frame.t','made.promoteStill(keptAt,reason.wire,at)')
has('annotate/AnnotatePen.kt','RecorderDock(context','RecordingHandle(context','out(sheet.ink==null)','if(told.paused())out(false)','if(expanded)View.VISIBLE else View.GONE','dock.indicator(if(told.micMuted())R.drawable.ic_own_mic_off','!told.micMuted()')
has('annotate/AnnotateInk.kt','InkMotion.opacity','put("laser",true)','put("pin",it)','put("inkColor"','put("inkWidth"','postInvalidateDelayed(200)','Clear the visible canvas')
has('meeting/MeetingService.kt','lease=RecordingLease.take(this)?:return leave()','RecordingOverlay(this,AnywhereAction.Meeting)','Hold.Person','while(discarding&&!finished)monitor.wait()','if(discard){val deleted=runCatching{store.delete(id)}.isSuccess','!visible(this@MeetingService)')
has('meeting/MeetingService.kt','boundary.changed(control, next)','boundary.accept(ticket, control, quiet)','if (causes == null)','pendingReasons = boundary.pending','old.pendingReasons - GapCause.Start','MeetingGap(samples * 1000 / RATE, 0, pending)','LiveMeeting(id, began, control.holds')
has('meeting/MeetingStore.kt','MeetingReasons.readHolds(said.optJSONArray("holds")?.words(), said.optBoolean("held"))','put("reasons", JSONArray(MeetingReasons.names(causes)))','MeetingGap.read(gaps.getJSONObject(i))','pending_gap_reasons')
has('meeting/MeetingActivity.kt','meetingTitle(now.holds)','if (!now.unknown)','if (now.manual) MeetingService.RESUME else MeetingService.PAUSE')
has('meeting/MeetingBar.kt','takeUnless { it.unknown }','if (it.manual) MeetingService.RESUME else MeetingService.PAUSE','meetingTitle(live.holds)')
has('recording/RecorderDock.kt','val manual=manualPaused()','pauseKey.isEnabled=canPause()')
has('recording/RecorderDock.kt','confirmingUntil>now','discard()','removeCallbacks(tick)')
has('recording/RecordingOverlay.kt','TYPE_APPLICATION_OVERLAY','FLAG_NOT_FOCUSABLE','Settings.canDrawOverlays','windows.safeDisplay(context,panel,maximum=true','WindowInsetsCompat.Type.mandatorySystemGestures()')
assert 'getInsetsIgnoringVisibility(mask)' in (src.parent/'PlatformCompat.kt').read_text()
private=has('recording/RecordingLease.kt','file.channel.tryLock()','lock.release()')
assert 'performEditorAction' not in annotate and 'sendKeyEvent' not in annotate
print('Recording source guards: explicit consent, visibility and lease, scoped projection + pause epoch, separate projection-only and current-epoch microphone gate, confirmed discard, styled ink and local subtitle, persistent overlay and notification fallback.')

# The two new recording counter paths follow actual persisted segments; no transcript editor observation is possible.
words=has('meeting/MeetingWords.kt','if(!measure)return Said','OutcomeWords.count(raw)','OutcomeWords.count(text)','speech.spent(job)')
meeting=has('meeting/MeetingService.kt','store.append(id,MeetingRules.Line(done,to,said?.text.orEmpty()))','measure=outcomeToken!=null','Stage.SegmentSaved')
assert meeting.index('store.append(id,MeetingRules.Line(done,to,said?.text.orEmpty()))')<meeting.index('outcome(SpeechOutcomeMetrics.Stage.SegmentSaved')
assert annotate.index('open.heard(done,said)')<annotate.index('event.stage(SpeechOutcomeMetrics.Stage.SegmentSaved')
link=has('diagnostics/RecordingOutcomes.kt','if(PrivateTyping.on(context))return intent','val ticket=SpeechOutcomeMetrics.start','UUID.randomUUID()','pending[token]?:return','!ticket.active','context.sendBroadcast(Intent(context,MeetingOutcomeReceiver::class.java)','if(key in keys&&value>=0)values.putLong(key,value)')
assert 'android:name=".own.MeetingOutcomeReceiver" android:exported="false"' in (root/'android/app/src/main/AndroidManifest.xml').read_text()
assert 'Said' not in link and 'putExtra(TOKEN,token)' in link and 'putExtra(METRICS,values)' in link
print('Outcome source: actual append-before-count, explicit local consent, app-private numeric-only Meeting capability, no new audio capture or transcript-edit claim.')
