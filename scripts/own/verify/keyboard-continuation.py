#!/usr/bin/env python3
"""Source-bound ownership invariant. Actual device/capture lifecycle is a distinct acceptance gate."""
from pathlib import Path
base=Path(__file__).resolve().parents[3]/'android/app/src/main/java/ly/anoma/hex'
names=['keyboard/HexKeyboard.kt','keyboard/KeyboardCapture.kt','own/recording/KeyboardSpeechService.kt','keyboard/StripView.kt','keyboard/PlaneTouch.kt','keyboard/EditingKeyPress.kt','keyboard/HardwareKeyHandler.kt','speech/MicCapture.kt']
args=[(base/n).read_text() for n in names]
def body(source,start,end):
    return source[source.index(start):source.index(end,source.index(start))]
def check(ime,bridge,service,strip,plane,space,hardware,mic):
    # All keyboard owner destruction and visibility callbacks only change presentation.
    for a,b in [('override fun onStartInput(','override fun onStartInputView('),('private fun leaveEditor(','internal fun emojiSearchOpen'),('override fun onDestroy()','private companion object'),('internal fun nextIme()','internal fun idleHint()'),('private fun modeChanged(','private fun recolor()')]:
        segment=body(ime,a,b)
        assert not any(token in segment for token in ('capture.leave(', 'capture.finishFrom(', 'finishSpeech()', 'capture.cancel(', 'capture.close('))
    assert 'capture.hide()' in body(ime,'private fun leaveEditor(','internal fun emojiSearchOpen')
    assert 'capture.detach()' in body(ime,'override fun onDestroy()','private companion object')
    for a,b in [('fun show(){','fun replayVisible()'),('fun hide(){','fun fieldChanged()'),('fun fieldChanged(){','fun detach()'),('fun detach(){','fun postReview(')]:
        segment=body(bridge,a,b)
        assert not any(token in segment for token in ('actual.start(', 'actual.finishFrom(', 'actual.cancel(', 'actual.cancelLatest(', 'actual.leave('))
    assert 'if(service==null&&!hasNewerRecording){closeActual()' in bridge
    assert 'currentInputConnection===input' in ime and 'field.takes(number,currentInputConnection!=null,engine.secure)' in ime
    assert 'take.connection.get()?.let{ime.acceptsSpeech(take.field,it)}==true' in bridge
    assert 'val take=takes[options.keyboardTakeId]?:run{options.measurement?.event("delivery original unavailable");return}' in bridge
    assert 'if(valid(take,ime)&&(shown&&ime?.isInputViewShown==true||options.postPlan==null))' in bridge
    assert 'val kept=service?.keep(text,raw,options.copy(mayLearn=false,learnFixes=false,measurement=null))==true' in bridge
    assert 'if(!foreground.keep(original,raw,options.copy(postPlan=null,mayLearn=false,learnFixes=false,measurement=null)))return false' in bridge
    assert ime.count('capture.keepReview(recoveryText,heard,safeOptions)')==2
    assert 'waiting.addLast(Completion(text,raw,options.copy(measurement=null)));refresh();return true' in service
    assert bridge.count('actual.start(options,take.field')==1
    assert 'fun activate(foreground:KeyboardSpeechService)' in bridge
    assert service.index('startTypedForeground(NOTE,note(owner,false),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)')<service.index('owner.activate(this)')
    assert 'if(owner!=null&&owner.waitingForForeground&&capture==null)begin(owner)' in service
    assert 'KeyboardContinuation.surface(true,owner.originalVisible' in service
    assert 'return START_NOT_STICKY' in service
    for s,marker,end in [(strip,'MotionEvent.ACTION_CANCEL -> {','return true'),(plane,'MotionEvent.ACTION_CANCEL -> {','borrowed = null'),(space,'MotionEvent.ACTION_CANCEL -> {','return true')]:
        segment=body(s,marker,end)
        assert 'finishSpeech()' not in segment and 'cancelSpeech()' not in segment
    assert 'if (!event.isCanceled && shortcutHolds' in hardware
    assert 'fun leave()' not in mic
check(*args)
for i,old,new in [(0,'capture.hide()','capture.finishFrom(null)'),(1,'fun hide(){shown=false;','fun hide(){actual.cancel();shown=false;'),(1,'if(valid(take,ime)&&(shown&&ime?.isInputViewShown==true||options.postPlan==null))','if(true)'),(2,'if(owner!=null&&owner.waitingForForeground&&capture==null)begin(owner)','if(owner!=null)begin(owner)'),(3,'// A system touch cancellation relinquishes','ime.finishSpeech() // A system touch cancellation relinquishes'),(6,'if (!event.isCanceled && shortcutHolds','if (shortcutHolds'),(1,'if(!foreground.keep(original,raw,options.copy(postPlan=null,mayLearn=false,learnFixes=false,measurement=null)))return false','foreground.keep(original,raw,options.copy(postPlan=null,mayLearn=false,learnFixes=false,measurement=null))')]:
    changed=args.copy();assert old in changed[i];changed[i]=changed[i].replace(old,new,1)
    try:check(*changed)
    except (AssertionError,ValueError):pass
    else:raise AssertionError('unsafe lifecycle mutation escaped')
print('Keyboard continuation: one ticket start, typed foreground before capture, hide/field/mode/destruction and canceled-pointer separation, exact original editor or explicit recovery; seven negative controls. Device replay separate.')
