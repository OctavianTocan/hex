#!/usr/bin/env python3
"""Exhaustive finite reference transition model, linked to the Android source guards.

This is not a Rattle/AnTT or Kotlin refinement proof. It explores the explicitly
specified finite lifecycle (two editors, advertised/rejected MIME, permission,
secure/hidden input, foreground recording ownership, pause, draft review and optional float). The
source anchors below fail closed when relevant production guards drift. Runtime
Android IPC, MediaRecorder, PopupWindow, and audio validity require ime-lab.
"""
from collections import deque
from dataclasses import dataclass, replace
from pathlib import Path
import hashlib

ROOT = Path(__file__).resolve().parents[3]
JAVA = ROOT / "android/app/src/main/java/ly/anoma/hex/keyboard"

# Explicit traceability: these guards are not a parser or a proof of code equivalence.
ANCHORS = {
    "AudioAttachmentBar.kt": (
        'private val session = ime.editorSession', 'connection === ime.currentInputConnection', 'ime.acceptsPaste(session)',
        'AudioAttachmentLink.begin(context)', 'AudioAttachmentLink.claimDelivery(id)', 'AudioAttachmentLink.review(context)',
        'ClipDescription.compareMimeTypes(AudioAttachmentFiles.MIME, it)', 'delivery.route(take.files.size == 1 && acceptsAudio(), ::canDeliver',
        'if (!unmarked || !canDeliver()) false else', 'if (!canDeliver()) return@runCatching false',
        'connection?.commitContent', 'InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION', 'Intent.createChooser(exported.shareIntent(context)',
        'AudioAttachmentLink.endDelivery(context, id, result == AudioDelivery.Result.Inserted)',
        'AudioAttachmentLink.controlsVisible(this, null)', 'MeetingLink.live == null', 'AnnotateLink.live == null',
    ),
    "../own/audio/AudioAttachmentService.kt": (
        'AudioAttachmentLink.claim(requested)', 'ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE', 'RecordingLease.take(this)',
        'closePart(true); update(AudioAttachmentLink.Phase.Paused)', 'clock?.resume(SystemClock.elapsedRealtime())',
        'if (!visible(this@AudioAttachmentService)', 'AudioAttachmentLink.controlsShown(owner)',
        'AudioAttachmentFiles.join(this, owner, ready)', 'stopForeground(STOP_FOREGROUND_REMOVE)', 'START_NOT_STICKY',
    ),
    "../own/audio/AudioAttachmentFiles.kt": ('voice-attachment-drafts', 'voice-attachments', 'file.copyTo(copy)', 'Intent.FLAG_GRANT_READ_URI_PERMISSION'),
    "../own/audio/AudioAttachmentLink.kt": ('fun claimDelivery(id: String)', 'pending == id', 'fun review(context: Context)', 'if (sent && current?.id == id) discard(context, id)'),
    "AudioDelivery.kt": (
        "if (!available) return Result.Ignored", "!active() -> retire(Result.Stale)",
        "supported && commit() -> retire(Result.Inserted)", "share() -> retire(Result.Shared)", "finally { delivering = false }",
    ),
    "FloatingDictation.kt": (
        'PopupWindow(content', 'isTouchable = true', 'isOutsideTouchable = false', 'isTouchModal = false',
        'moves.floatingVoice && available()', 'ime.isInputViewShown', 'ime.engine.mayReadAloud',
        'session == ime.editorSession', 'connection === ime.currentInputConnection',
        'if (owns() && phase == SpeechPhase.Idle) ime.beginSpeech()',
        'if (owns() && phase != SpeechPhase.Idle) ime.cancelSpeech()',
        'ime.finishSpeech()', 'if (!placed) { rejected = session; dismiss() }',
        'host.removeCallbacks(place)', 'popup.dismiss()', 'content.clear(); phase = SpeechPhase.Idle',
    ),
    "FloatingSurface.kt": ('scope.clear(); label.text = ""', 'check(actions == null)', 'actions?.mic?.invoke()'),
    "KeyboardView.kt": (
        'if (audioAttachment != null || conversation != null) freeStrip()', 'audioAttachment?.close()',
        'take++; input = null; lastSpeechWords = ""; floating?.dismiss()', 'floating?.heard(text)', 'input !== ime.currentInputConnection',
        'draft.show(text, true', 'composeSpeech = cursor && moves.liveCompose',
    ),
    "HexKeyboard.kt": ('view?.reset(); view?.cancelGestures(); engine.leave()', 'view?.clearTranscript()', 'capture.cancelLatest()'),
}


def linked_sources():
    for name, anchors in ANCHORS.items():
        data = (JAVA / name).read_bytes()
        missing = [line for line in anchors if line not in data.decode()]
        if missing:
            raise AssertionError(f"Review model against changed {name}: {missing}")
        print(f"source {name}: {len(anchors)} anchors sha256={hashlib.sha256(data).hexdigest()}")
    audio = (JAVA / 'AudioAttachmentBar.kt').read_text()
    assert audio.count('connection?.commitContent') == 1 and audio.count('Intent.createChooser(exported.shareIntent(context)') == 1
    assert 'InputContentInfo(exported.uris.single(),' in audio and 'AudioAttachmentLink.claimDelivery(id)' in audio
    assert 'performEditorAction' not in audio and 'sendKeyEvent' not in audio
    provider = (ROOT / 'android/app/src/main/res/xml/words_files.xml').read_text()
    assert 'path="voice-attachments/"' in provider and 'voice-attachment-drafts' not in provider


@dataclass(frozen=True)
class State:
    editor: int = 0
    visible: bool = True
    permission: bool = True
    notification: bool = True
    safe: bool = True
    # 0 unsupported, 1 advertises and accepts, 2 advertises and refuses.
    mime: int = 1
    audio: str = "idle"  # idle, recording, paused, ready, preview, delivered
    audio_owner: int = -1
    file: str = "none"  # none, draft, pending, granted (only after explicit delivery)
    share_only: bool = False
    transfer: str = "none"  # none, editor, chooser
    float_enabled: bool = False
    float_rejected: bool = False
    float_phase: str = "idle"  # idle, listening, transcribing
    float_owner: int = -1
    partial: bool = False
    inserted: bool = False
    sent: bool = False


def close_audio(s):
    return replace(s, audio="idle", audio_owner=-1, share_only=False,
                   file="granted" if s.transfer != "none" else "none")


def retire(s):
    return replace(s, audio_owner=-1, audio="ready" if s.audio == "preview" else s.audio,
                   float_phase="idle", float_owner=-1, partial=False)


def stop_capture(s):
    return replace(s, audio="ready") if s.audio in ("recording", "paused") else s


def can_deliver(s):
    return s.visible and s.safe and s.audio_owner == s.editor


def can_capture(s):
    return s.visible and s.safe and s.permission


def float_visible(s):
    return s.float_enabled and not s.float_rejected and s.visible and s.safe and (s.audio == "idle" or s.audio == "ready" and s.audio_owner < 0)


def transitions(s, broken=""):
    # An editor exit retires its attachment destination but not an explicitly visible persistent capture.
    moved = retire(s)
    if broken == "stale_owner":
        moved = s
    yield "switch field", replace(moved, editor=1-s.editor, float_rejected=False)
    yield "hide", replace(retire(s), visible=False)
    yield "show", replace(s, visible=True)
    yield "revoke permission", replace(stop_capture(retire(s)), permission=False)
    yield "hide notification", replace(stop_capture(s), notification=False)
    yield "restore notification", replace(s, notification=True)
    yield "restore permission", replace(s, permission=True)
    yield "secure", replace(retire(s), safe=False)
    yield "normal", replace(s, safe=True)
    for mime in range(3):
        yield f"advertise {mime}", replace(retire(s), mime=mime)
    yield "enable float", replace(s, float_enabled=True)
    # Disabling the optional UI does not cancel the underlying already-recording normal strip. This model
    # leaves the shared capture live until an explicit strip cancel/finish or field exit.
    yield "disable float", replace(s, float_enabled=False)
    yield "popup rejects token", replace(s, float_rejected=True)
    if can_capture(s) and s.notification and s.transfer == "none" and (s.audio == "idle" or s.audio in ("ready", "preview") and can_deliver(s)) and s.float_phase == "idle":
        yield "record/re-record tap", replace(s, audio="recording", audio_owner=s.editor, file="draft", share_only=(s.mime == 0 and broken != "no_mime"))
    if s.audio in ("recording", "paused"):
        yield "stop succeeds", replace(s, audio="ready")
        yield "stop fails", close_audio(s)
        if s.audio == "recording": yield "pause tap", replace(s, audio="paused")
        if s.audio == "paused" and s.permission and s.notification: yield "resume tap", replace(s, audio="recording")
    if s.audio in ("ready", "preview"):
        if s.float_phase == "idle":
            yield "preview toggle", replace(s, audio="ready" if s.audio == "preview" else "preview")
        if can_deliver(s) and s.transfer == "none":
            if s.share_only:
                yield "share tap chooser accepted", replace(s, audio="ready", file="draft", transfer="chooser")
                yield "share tap chooser failed", replace(s, audio="ready", file="pending")
            elif s.mime == 1:
                yield "attach tap accepted", replace(s, audio="delivered", file="granted", transfer="editor")
            elif s.mime == 2:
                refused = replace(s, audio="ready", file="pending")
                yield "attach tap refused: chooser accepted", replace(refused, audio="ready", file="draft", transfer="chooser")
                yield "attach tap refused: chooser failed", refused
                # The original editor may disappear during synchronous commitContent; never follow its replacement.
                yield "attach tap refused: editor gone", replace(retire(s), editor=1-s.editor)
                if broken == "stale_fallback":
                    yield "attach tap refused: editor gone", replace(refused, audio="delivered", file="granted", transfer="chooser", editor=1-s.editor)
            elif broken == "no_mime":
                yield "attach tap accepted", replace(s, audio="delivered", file="granted", transfer="editor")
    if s.audio == "ready" and s.transfer == "none" and not can_deliver(s):
        yield "review share tap", replace(retire(s), audio="ready", file="draft", transfer="chooser")
    if broken == "implicit_share" and s.audio == "ready":
        yield "automatic chooser", replace(s, audio="delivered", file="granted", transfer="chooser")
    if s.audio in ("recording", "paused", "ready", "preview", "delivered"):
        discarded = close_audio(s)
        if broken == "cancel_leaks" and s.transfer == "none":
            discarded = replace(discarded, file="draft")
        yield "discard/close", discarded
    if can_capture(s) and float_visible(s) and s.float_phase == "idle":
        yield "float mic tap", replace(s, float_phase="listening", float_owner=s.editor, inserted=False)
    if s.float_phase == "listening":
        yield "capture partial", replace(s, partial=True)
        yield "confirm tap", replace(s, float_phase="transcribing")
        if broken == "auto_send":
            yield "capture partial auto send", replace(s, sent=True)
    if s.float_phase != "idle":
        yield "cancel tap", replace(s, float_phase="idle", float_owner=-1, partial=False)
    if s.float_phase == "transcribing":
        yield "final arrives", replace(s, float_phase="idle", float_owner=-1, partial=False, inserted=can_capture(s) and s.float_owner == s.editor)


def invariant(previous, event, s, broken):
    assert not s.sent, "a microphone or confirmation sent a message"
    if s.audio in ("recording", "paused", "ready", "preview"):
        assert s.file in ("draft", "pending"), "ungranted audio file missing or exposed"
    if s.audio in ("recording", "paused"):
        assert s.permission and s.notification, "persistent microphone without visible authorization"
    if event in ("switch field", "hide", "secure") or event.startswith("advertise "):
        assert s.audio_owner == -1, "attachment destination retained after editor loss"
    if s.audio == "idle" and s.transfer == "none":
        assert s.file == "none", "private draft left after discard"
    if s.file == "granted":
        assert s.transfer != "none", "file retained without explicit destination"
    if s.transfer != previous.transfer:
        assert previous.transfer == "none" and (can_deliver(previous) or event == "review share tap")
        if s.transfer == "editor":
            assert event == "attach tap accepted" and previous.mime == 1 and not previous.share_only, "unadvertised/non-explicit attachment"
        else:
            assert ((event == "share tap chooser accepted" and previous.share_only and previous.mime == 0) or
                    (event == "attach tap refused: chooser accepted" and not previous.share_only and previous.mime == 2 and s.editor == previous.editor) or
                    (event == "review share tap" and not can_deliver(previous))), "chooser outside an explicit unsupported/rejected attachment in the same editor"
    if s.float_phase != "idle":
        assert can_capture(s) and s.float_owner == s.editor, "floating take kept beyond its editor or window"
        assert s.audio not in ("recording", "paused", "preview"), "two microphone/preview owners"
    if s.partial:
        assert s.float_phase in ("listening", "transcribing"), "partial survived capture end"
    if s.inserted and not previous.inserted:
        assert event == "final arrives" and previous.float_phase == "transcribing" and can_capture(previous), "unconfirmed floating text insertion"
    if event == "capture partial":
        assert s.transfer == previous.transfer and s.inserted == previous.inserted
    # An unadvertised destination routes straight to the chooser on its explicit attachment tap.
    if s.audio in ("recording", "paused", "ready", "preview") and s.mime == 0 and s.audio_owner == s.editor:
        assert s.share_only, "unadvertised MIME entered direct-attach path"


def explore(broken=""):
    initial = State()
    queue = deque([(initial, ())])
    seen = {initial}
    edges = 0
    witnesses = set()
    while queue:
        before, trace = queue.popleft()
        for event, after in transitions(before, broken):
            edges += 1
            try:
                invariant(before, event, after, broken)
            except AssertionError as fault:
                return (len(seen), edges, trace + (event,), str(fault))
            if event in ("attach tap accepted", "attach tap refused: chooser accepted", "attach tap refused: chooser failed", "attach tap refused: editor gone", "share tap chooser accepted", "discard/close", "capture partial", "final arrives", "popup rejects token"):
                witnesses.add(event)
            if after not in seen:
                seen.add(after); queue.append((after, trace + (event,)))
    assert len(witnesses) == 9, f"Unreachable outcomes: {witnesses}"
    return len(seen), edges, (), ""


if __name__ == "__main__":
    linked_sources()
    states, edges, path, reason = explore()
    assert not reason, f"reference violation: {path}: {reason}"
    print(f"bounded finite-state reference: {states} states, {edges} edges, nine reachability witnesses, no invariant violations")
    for negative in ("stale_owner", "implicit_share", "stale_fallback", "cancel_leaks", "auto_send", "no_mime"):
        _, _, path, reason = explore(negative)
        assert reason, f"negative control was not detected: {negative}"
        print(f"negative control {negative}: {reason}; {' -> '.join(path)}")
