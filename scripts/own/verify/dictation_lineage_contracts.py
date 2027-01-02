from pathlib import Path
r=Path(__file__).resolve().parents[3]/'android/app/src/main/java/ly/anoma/hex'
read=lambda p:(r/p).read_text()
m=read('speech/MicCapture.kt');q=read('speech/SpeechMeasurement.kt');d=read('speech/CaptureDecoder.kt');k=read('keyboard/KeyboardCapture.kt');e=read('keyboard/KeyboardEngine.kt');h=read('keyboard/HexKeyboard.kt');s=read('keyboard/SpeechRecovery.kt');l=read('own/diagnostics/LocalHistory.kt');x=read('own/settings/AnalyticsShare.kt')
assert 'options.mayLearn && command == null' in m and 'mayMeasure() && mayLogHistory()' in m
assert 'ticket.eventId=ticket.measurement?.id?:0L' in m and 'val id = ticket.eventId.takeIf{it>0}' in m
assert 'if(ended)return;ended=true' in q and 'session===KeyboardStats.consent' in q and 'LongArray(Work.entries.size)' in q
assert 'Map<String,Long>' in q and all(field not in q for field in ('SpeechOptions','AudioRecord','InputConnection','ShortArray','ByteArray','transcript:','text:','editor:'))
assert 'ticket.preview?.takeIf { it.window == window }' in m and 'ticket.preview?.takeIf { it.window == window }' in d
assert 'FinalTailRejected' in d and 'read(window)} else join(prefix,last)' in d
assert 'actual.cancel(interrupted=true)' in k and 'if(valid(take,ime)' in k and 'retained for explicit recovery' in k
assert 'target.exchangeAt(at, previous, text, selStart, selEnd)' in e and 'also{if(it)observed?.invoke(false)}' in e and 'observed?.invoke(true)' in e
assert 'measurement?.takeIf{measureField()}' in e and 'editor readback verified' in e and 'editor dispatch only' in e
assert 'if (outcome == SpeechDelivery.Result.Deferred)' in h and 'measurement=null' in s and 'measurement=null' in k
assert 'dropped.incrementAndGet(kind.code)' in l and 'failedWrites.incrementAndGet(kind.code)' in l and 'current app process' in x
print('Dictation: exact capture identity, original eligibility, real readback vs dispatch/recovery, identical exact-audio preview/tail guards, bounded drop counts; source bindings only.')
