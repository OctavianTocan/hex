"""Bind the actual app integration to the narrow turn contract; do not claim an Android E2E proof."""
from pathlib import Path
root=Path(__file__).resolve().parents[3]; src=root/'android/app/src/main/java/ly/anoma/hex'
ui=(src/'keyboard/WalkiePanel.kt').read_text(); ime=(src/'keyboard/HexKeyboard.kt').read_text(); capture=(src/'speech/MicCapture.kt').read_text(); view=(src/'keyboard/KeyboardView.kt').read_text()
assert 'performEditorAction' not in ui and 'sendKeyEvent' not in ui and 'http://' not in ui and 'https://' not in ui
assert ui.count('commitText(words,1)')==1 and 'turn.insert(session)' in ui
assert 'command={words,owner->if(view?.ownsConversation(panel)==true)panel.heard(take,owner,words)}' in ime
assert 'capture.start(options,editorSession,command=' in ime and 'live=false' in ime and 'mayLearn=false' in ime
assert 'if (command == null) insert(text' in capture and 'else if (!next.left) command(text, next.field)' in capture
assert 'if (view?.conversationOpen == true) return false' in ime
assert 'connection===ime.currentInputConnection' in ui and 'ime.editorSession==session' in ui and 'ime.acceptsPaste(session)' in ui and 'ime.engine.mayReadAloud' in ui
assert 'if(capturing)ime.cancelWalkieTurn(this)' in ui and 'removeCallbacks(watch)' in ui and 'reader?.stop()' in ui
assert 'if (audioAttachment != null || conversation != null) freeStrip()' in view and 'if (conversation != null) { closeConversation(); return }' in view
assert 'primaryClip?.getItemAt(0)?.text' in ui and 'coerceToText' not in ui and 'IS_SENSITIVE' in ui
assert 'readText(words: String)' in ui and 'turn.read(session)' in ui
print('11 source bindings: explicit draft commit, command-only decode, field ownership, private input gate, no auto-send, local voice and explicit copied-text read')
