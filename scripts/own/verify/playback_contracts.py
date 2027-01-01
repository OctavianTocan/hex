"""Bind named playback rules to the actual editor/service/AudioTrack code, not to an arbitrary app."""
from pathlib import Path
root=Path(__file__).resolve().parents[3]; src=root/'android/app/src/main/java/ly/anoma/hex'
service=(src/'own/speech/PlaybackService.kt').read_text(); read=(src/'own/speech/ReadAloud.kt').read_text(); voice=(src/'own/speech/Voicing.kt').read_text(); bar=(src/'keyboard/ReadBar.kt').read_text(); keyboard=(src/'keyboard/KeyboardView.kt').read_text(); ime=(src/'keyboard/HexKeyboard.kt').read_text(); settings=(src/'own/settings/VoicesPage.kt').read_text(); manifest=(root/'android/app/src/main/AndroidManifest.xml').read_text()
assert 'FOREGROUND_SERVICE_MEDIA_PLAYBACK' in manifest and 'android:name=".own.PlaybackService" android:exported="false" android:foregroundServiceType="mediaPlayback"' in manifest
assert 'startForegroundService(PlaybackService.intent(context, next.ticket))' in service and 'startTypedForeground(NOTE, note(wanted), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)' in service
assert 'if (Playback.owns(wanted)) Playback.ready(wanted, this) else retire(wanted, startId)' in service and 'rules.ready(ticket)' in service
assert 'if (wanted == ticket && Playback.owns(wanted)) Playback.finish(wanted, false)' in service and 'START_NOT_STICKY' in service
assert 'if (startId == null) stopSelf() else stopSelf(startId)' in service
assert 'if (!rules.close(ticket)) return' in service and 'if (ticket != owner) return' in service and 'current.service?.retire(ticket)' in service and 'stopForeground(STOP_FOREGROUND_REMOVE)' in service
assert '.putExtra(TICKET, ticket)' in service and '.putExtra(TICKET, owner)' in service and service.count('putExtra(')==2
assert 'Notification.VISIBILITY_SECRET' in service and 'FLAG_IMMUTABLE' in service and 'setContentText(getString(R.string.read_note))' in service
assert 'if (!trial && !Playback.started(ticket)) return' in read and '!= AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return end(State.Blocked)' in read
assert 'state = State.Starting' in read and 'override fun started() { if (state == State.Starting && begun) { state = State.Reading' in read
assert 'voice.pause(); runCatching { audio.abandonAudioFocusRequest(focus) }' in read and read.count('Playback.close(ticket); ticket = 0')==2
assert 'if (trial || over || voice is PhoneVoicing) return false' in read and 'override fun stalled() { end(State.Stalled) }' in read
assert 'while (paused && !closed) { writes.reset(); lock.wait() }' in voice and 'writes.stalled(SystemClock.elapsedRealtime(), at.toLong(), took == 0)' in voice
assert 'val moved = head > reportedHead' in voice and 'if (PlaybackWatch.spoken(head, firstVoiceFrame)) { hears.started();' in voice
assert 'progress.stalled(SystemClock.elapsedRealtime(), head, waiting)' in voice and 'if (stalled) hears.stalled()' in voice
assert 'firstVoiceFrame = written + first' in voice and 'if (synchronized(lock) { !PlaybackWatch.spoken(written, firstVoiceFrame) }) return stall()' in voice and 'if (out.sampleRate != rate) return false' in voice
assert 'ReadAloud.State.Blocked -> context.getString(R.string.read_blocked)' in bar and 'ReadAloud.State.Stalled -> context.getString(R.string.read_stalled)' in bar
assert 'val text = when (val found = ime.engine.readable())' in keyboard and 'reading?.first?.stop()' in keyboard
assert 'fun retireReader() { if (reading != null || conversation != null) freeStrip() }' in keyboard and ime.count('view?.retireReader()')==2
assert 'view?.reset()' in ime and 'Lifecycle.Event.ON_STOP) quiet()' in settings
print('Playback bindings: explicit visible reader launches nonexported playback-only service, exact ticket/stop, focus-before-audio and actual progress before words, paused/terminal close, bounded PCM stall, generic notification, trial/fallback and error display.')
