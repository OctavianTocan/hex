from pathlib import Path
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex'
engine=(src/'keyboard/KeyboardEngine.kt').read_text();live=(src/'keyboard/NextKey.kt').read_text();preview=(src/'own/settings/NextKeyPage.kt').read_text();word=(src/'typing/TypingWord.kt').read_text();prefs=(src/'typing/TypingPreferences.kt').read_text();metric=(src/'keyboard/HintLook.kt').read_text();renderer=(src/'keyboard/NextKeyRenderer.kt').read_text()
assert 'if (!feedback.nextKey || w == null || secure || !learnsTyping || privately() || exactField || keyEventEditor)' in engine
assert 'hintRequest == ticket && feedback.nextKey && !secure && learnsTyping && !privately() && !exactField && !keyEventEditor && word === w && w.token == typed && edits == at' in engine
assert 'KeyboardStats.consent?.takeIf { measureField() }' in engine and 'IME_FLAG_NO_PERSONALIZED_LEARNING' in engine
assert 'session === KeyboardStats.consent && counts.isNotEmpty()' in engine and 'details = counts' in engine
assert 'plane.ime.engine.nextKeyDrawn(next,look.strength,firstEdgeAlpha,frame.reveal)' in live and 'if (!first && !twin) return' in live and 'if (!seen)' in live
assert 'NextKeyRenderer()' in live and 'NextKeyRenderer()' in preview and 'HintFrame.at' in live and 'HintFrame.at' in preview
assert 'SceneMotionSetting' in live and 'SceneMotionSetting' in preview and 'if (!frame.done) plane.postInvalidateDelayed' in live
assert 'policy.stop(); letter = null' in live and 'Note' not in metric
assert '0.78' not in word and 'if (token.length == 1) .78 else .58' in word and 'mass[first] < second * 1.8' in word
assert 'if(cancelled()){observe?.invoke(KeyHintReason.Cancelled,null);return@predict null}' in word and 'a.confidence - b.confidence >= .22' in engine
assert 'val nextKeyLook get()' in prefs and 'coerceIn(HintLook.STRENGTH)' in prefs
assert 'commitText' not in live+renderer and 'setSelection' not in live+renderer and 'Clipboard' not in live+renderer
assert 'Map<String, Long>' in metric and 'Map<String, String>' not in metric and 'Char' not in metric
print('Next-key bindings: same ticket/word/edit, protected and consent-eligible aggregates only, actual visible draw, shared motion renderer/settings, finite/system motion, unchanged scoring and no editor mutation.')
