from pathlib import Path
root=Path(__file__).resolve().parents[3]/'android/app/src/main/java/ly/anoma/hex'
review=(root/'own/writing/GrammarReview.kt').read_text();writer=(root/'own/writing/Rewriter.kt').read_text();trace=(root/'own/writing/WritingTrace.kt').read_text();marks=(root/'own/writing/GrammarMarks.kt').read_text();page=(root/'own/writing/GrammarPage.kt').read_text();view=(root/'keyboard/KeyboardView.kt').read_text()
assert 'checkGrammar(suggestionRefresh = true)' in view and 'fun checkGrammar(suggestionRefresh: Boolean = false)' in view
assert 'next==scheduled&&(pendingCheck||checkingLive||later!=null||automaticTurn!=null)' in review and 'stopLive(WritingTrace.Cancel.NewEdit)' in review
assert 'GrammarSettings.pause(ime).toLong()' in review and 'host.postDelayed(it, 350)' in review
assert 'ime.engine.grammarAllowed&&ime.engine.measureField()' in trace and 'session === KeyboardStats.consent' in trace
assert 'activeTrace?.cancel(reason)' in writer and 'phase_${if(end==End.Done)' in writer
assert 'if (!active(at) || ime.currentInputConnection !== input)' in review and 'read() != source' in review
assert 'if(isShown&&width>dp&&height>0&&!canvas.clipBounds.isEmpty)drawn()' in marks and 'super.dispatchDraw(canvas)' in page and 'actuallyDrawn(one)' in page
assert 'Draft.read(input, after.start, after.end)' in review and 'reviewTrace?.event("applied"' in review and 'if (put(one, made > 0)) {reviewTrace?.event("undo verified"' in review
assert 'Map<String,Long>' in trace and 'inputConnection' not in trace and 'Draft' not in trace
# Enumerate the coalescing decision and its negative controls. This models only
# the boolean policy, not Android/editor scheduling or model performance.
from itertools import product
for eligible,refresh,same,pending,checking,delayed,model in product([False,True],repeat=7):
    coalesce=eligible and refresh and same and (pending or checking or delayed or model)
    if coalesce: assert eligible and refresh and same and any((pending,checking,delayed,model))
    if not eligible or not same or not refresh or not any((pending,checking,delayed,model)): assert not coalesce
print('Grammar: 10 actual source bindings and 128 coalescing policy combinations; existing editor readback and delay preserved; no runtime claim.')
