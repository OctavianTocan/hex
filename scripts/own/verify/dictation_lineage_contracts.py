from pathlib import Path
r=Path(__file__).resolve().parents[3]/'android/app/src/main/java/ly/anoma/hex'
read=lambda p:(r/p).read_text()
m=read('speech/MicCapture.kt');q=read('speech/SpeechMeasurement.kt');d=read('speech/CaptureDecoder.kt');k=read('keyboard/KeyboardCapture.kt');e=read('keyboard/KeyboardEngine.kt');h=read('keyboard/HexKeyboard.kt');s=read('keyboard/SpeechRecovery.kt');l=read('own/diagnostics/LocalHistory.kt');x=read('own/settings/AnalyticsShare.kt')
assert 'eligibleKeyboard=place==DictationPlace.Keyboard&&options.mayLearn&&command==null&&mayLogHistory()' in m and 'if(eligibleKeyboard&&mayMeasure())' in m
assert 'val id=outcome?.id?:ly.anoma.hex.own.KeyboardStats.id()' in m and 'ticket.eventId=id' in m and 'val id = ticket.eventId.takeIf{it>0}' in m
assert 'if(ended)return;ended=true' in q and 'session!=null&&session===KeyboardStats.consent' in q and 'LongArray(Work.entries.size)' in q
assert 'Map<String,Long>' in q and all(field not in q for field in ('SpeechOptions','AudioRecord','InputConnection','ShortArray','ByteArray','transcript:','text:','editor:'))
assert 'ticket.preview?.takeIf { it.window == window }' in m and 'ticket.preview?.takeIf { it.window == window }' in d
assert 'FinalTailRejected' in d and 'read(window)} else join(prefix,last)' in d
assert 'actual.cancel(interrupted=true)' in k and 'if(valid(take,ime)' in k and 'retained for explicit recovery' in k
assert 'target.exchangeAt(at, previous, text, selStart, selEnd)' in e and 'also{if(it)observed?.invoke(false)}' in e and 'observed?.invoke(true)' in e
assert 'measurement?.takeIf{measureField()}' in e and 'editor readback verified' in e and 'editor dispatch only' in e
assert 'if (outcome == SpeechDelivery.Result.Deferred)' in h and 'measurement=null' in s and 'measurement=null' in k
assert 'dropped.incrementAndGet(kind.code)' in l and 'failedWrites.incrementAndGet(kind.code)' in l and 'current app process' in x
print('Dictation: exact capture identity, original eligibility, real readback vs dispatch/recovery, identical exact-audio preview/tail guards, bounded drop counts; source bindings only.')

# New content-free independently gated outcomes. The old 60-second learning tracker is unchanged.
t=read('keyboard/DictationOutcomeTracker.kt');o=read('speech/SpeechOutcomeMetrics.kt')
assert 'WINDOW_MS=20_000L' in t and 'if(elapsed>WINDOW_MS)' in t and 'target.dictationOutcomeWindow' in t
assert 't.owner!==target.connectionToken' in t and 'if(!eligible()||!t.event.active){discard();return}' in t
assert 'if(!measureField())outcome?.finish' in e and 'outcomes.discard();main?.removeCallbacks(checkOutcome)' in e
assert 'if(verified)outcomes.inserted' in e and 'End.DispatchOnly' in e and 'if(verified)outcomes.undone()' in e
assert 'performance === KeyboardStats.consent' in o and 'stats === TypingStats.consent' in o and 'if (end != End.Protected)' in o
assert 'KeyboardStats.event(performance,"Dictation outcome",model,result' in o and 'statsToken=stats' in o
assert 'if(t.left.isEmpty()&&t.right.isEmpty()' in t and 'delta.retained==0L' in t
assert 'private val privacyRevision=privacyEpoch.get()' in o and 'privacyRevision==privacyEpoch.get()' in o
assert 'options.mayLearn&&ime.canLogSpeech()' in k and 'originOutcome=take.outcome' in k
assert 'originOutcome?.takeIf{it.active}' in m and 'take.outcome?.finish(end)' in k
print('New outcome source: same-owner verified bounded edit observer; actual consent, no-learning gate, no raw persisted fields; ambiguous/reused editor and dispatch guards; learning enum remains distinct.')
