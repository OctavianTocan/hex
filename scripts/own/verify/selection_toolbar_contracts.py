from pathlib import Path
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex'
model=(src/'own/keyboard/SelectionMotion.kt').read_text();actions=(src/'own/settings/EditPage.kt').read_text();row=(src/'own/keyboard/EditingRow.kt').read_text();view=(src/'keyboard/KeyboardView.kt').read_text()
assert 'span.anchor,window.offset+target' in model and 'it.agrees(reportedStart,reportedEnd)' in model
assert 'clusters.isBoundary(window.start)' in model and 'clusters.preceding(focus)' in model and 'clusters.following(focus)' in model
assert 'Bidi.requiresBidi' in model and 'if(bidi.isMixed)return null' in model
assert 'offset <= Int.MAX_VALUE - text.length' in model and 'SelectionStep.Boundary' in model
assert 'selectionMode.read(owner,ime.acceptsPaste(owner) && !ime.engine.secure)' in actions and 'selectionMode.choose(value,owner,ime.acceptsPaste(owner) && !ime.engine.secure)' in actions
assert 'if(owner!=editor||!eligible){owner=editor;active=false}' in model and 'ime.acceptsPaste(owner) && ime.currentInputConnection === connection' in actions
assert 'if(owns(owner,input)&&runCatching{input.setSelection(range.anchor,range.focus)}.getOrDefault(false))' in actions
assert 'if(owns(owner,input))sendOn(input,code,meta) else selecting=false' in actions
assert 'SelectionStep.Boundary -> return' in actions and 'hintMaxChars=MAX_TEXT' in actions and 'around.length>MAX_TEXT' in actions
assert 'Build.VERSION.SDK_INT<31' in actions and 'getSurroundingText(WINDOW_SIDE,WINDOW_SIDE,0)' in actions
assert 'if (ime.engine.secure) { selecting = false; sendOn(input,code,0); return }' in actions
assert 'if (secure) selecting = false' in actions and 'enable(select, !empty && !secure)' in actions
assert 'selected = start >= 0 && end >= 0 && start != end' in actions and 'actions.selected = start >= 0 && end >= 0 && start != end' in row
assert 'if (actions.selected && start == end) actions.selecting = false' not in row
assert 'if (returnedToIdle) edit?.reset() else if (phase == SpeechPhase.Idle) edit?.sync() else edit?.update()' in view
assert 'grammar.reset()' in view and 'edit?.reset(); heldAt = null' in view
assert 'commitText' not in model and 'deleteSurroundingText' not in model and 'Clipboard' not in model
print('Selection source bindings: same-editor direct range, bounded ephemeral reads, cluster boundaries, RTL fallback, native unsupported path, explicit mode/focus/secure reset and no text replacement.')
