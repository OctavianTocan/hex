#!/usr/bin/env python3
"""Finite source binding for stable bubble, real input windows and cleanup. Not a runtime claim."""
from pathlib import Path
p=Path(__file__).resolve().parents[3]/'android/app/src/main/java/ly/anoma/hex/own/anywhere/AnywhereWindow.kt'

def check(s):
    layout=s.split('private fun layout(',1)[1].split('private fun cancel()',1)[0]
    build=s.split('private fun buildMenu(',1)[1].split('private fun retireMenuWindows()',1)[0]
    paint=s.split('private fun paintMenu(',1)[1].split('private fun animateTo(',1)[0]
    # The only real bubble is installed once, moved only for a changed actual idle frame, and
    # updated in-place for the close glyph. Menus never resize/reposition that input surface.
    assert s.count('private val bodyView=FrameLayout(context)')==1 and s.count('root.addView(bodyView,')==1
    assert s.count('windows.updateViewLayout(root,params)')==1
    assert 'if(!mounted||placed!=idle){setFrame(params,idle);' in layout
    assert 'private val launcherGlyph=bodyGlyph(R.drawable.ic_own_anywhere)' in s and 'private val closeGlyph=bodyGlyph(R.drawable.ic_cancel)' in s
    assert 'launcherGlyph.alpha=1-p;closeGlyph.alpha=p' in s and 'paintGlyphs(effect)' in paint
    assert 'WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH' in s and 'ACTION_OUTSIDE){if(expanded){cancel();collapse()};return false}' in s
    assert 'private val visualParams=window("h4x Anywhere fan",false)' in s
    assert 'flags=flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE' in s and 'maximumObscuringOpacityForTouch' in s
    assert 'windows.addView(sheet,visualParams)' in build
    assert 'frame=window("h4x Anywhere action",false)' in build and 'setFrame(frame,abs)' in build
    assert 'target.frame.alpha=if(hit)1f else 0f' in paint
    assert 'target.frame.flags=if(hit)target.frame.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()' in paint
    assert 'for(target in petals.asReversed())runCatching{windows.removeViewImmediate(target.view)}' in s
    assert 'cluster?.let{runCatching{windows.removeViewImmediate(it)}}' in s
    assert 'if(area!=null&&area!=a){cancel();dropMenu()}' in layout
    assert 'if(expanded&&!closing&&gesture.mode!=AnywhereGesture.Mode.Marking&&effect>=.68f)commit(action)' in s
    assert 'gesture.up(e.rawX,e.rawY,id)' in s and 'mark(e.rawX,e.rawY,true)' in s
    assert 'if(action!=null)commit(action)else collapse()' in s and 'if(mounted&&expanded&&closing){dropMenu();choose(action)}' in s
    assert 'if(release)AnywhereSelection.eligible(body,targets,x,y)' in s
    assert 'PillPlacement.Box(f.x+left,f.y+top,(right-left).coerceAtLeast(0),(bottom-top).coerceAtLeast(0))' in s and 'screen(panel,rect)' in s
    assert 'ValueAnimator.areAnimatorsEnabled()' in s and 'isPowerSaveMode!=true' in s
    assert 'PRIVATE_FLAG_NO_MOVE_ANIMATION' not in s and 'hidden' not in s.lower()

if __name__=='__main__':
    text=p.read_text();check(text)
    for wrong in [text.replace('if(!mounted||placed!=idle){setFrame(params,idle);','if(true){setFrame(params,idle);'),
                  text.replace('windows.addView(sheet,visualParams)','windows.addView(sheet,params)'),
                  text.replace('if(release)AnywhereSelection.eligible(body,targets,x,y)','if(release)hovered')]:
        try:check(wrong)
        except AssertionError:pass
        else:raise AssertionError('window isolation negative control escaped')
    print('Stable bubble frame, isolated actual targets, non-touch visual opacity, no move/system override, cleanup and reduced motion source bindings; three negative controls. Runtime checks remain separate.')
