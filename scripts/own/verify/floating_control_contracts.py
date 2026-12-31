from pathlib import Path
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex'
view=(src/'keyboard/FloatingDictation.kt').read_text();surface=(src/'keyboard/FloatingSurface.kt').read_text();preview=(src/'own/motion/MotionPage.kt').read_text();place=(src/'keyboard/FloatingPlacement.kt').read_text();moves=(src/'own/motion/Moves.kt').read_text();collapsed=(src/'keyboard/MovingPill.kt').read_text();pill=(src/'keyboard/VoicePill.kt').read_text()
assert 'isTouchable = true; isOutsideTouchable = false; isTouchModal = false' in view and 'PopupWindow(content' in view
assert 'ime.isInputViewShown && !ime.isFullscreenMode && ime.currentInputConnection != null && ime.engine.mayReadAloud' in view
assert 'session == ime.editorSession' in view and 'connection === ime.currentInputConnection' in view
assert 'currentWindowMetrics' in view and 'WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()' in view
assert 'bottom = where[1] - dp(52)' in view and 'PillPlacement.Area(left, top, right - left, bottom - top)' in view
assert '(drag.draft ?: moves.floatingAnchor).fit(available, wanted, height, minimum) ?: return dismiss()' in view
assert 'side * 2 else side * 3 + 48' in view and 'FrameLayout.LayoutParams(side, side' in surface and 'val SIZE = 100..140' in place
assert 'setOnTouchListener { _, event -> actions.touch(event) }' in surface and 'touch = ::moveHandle' in view and 'if (!owns()) { drag.cancel(); return false }' in view
assert 'ACTION_POINTER_DOWN -> { drag.interrupt(); position() }' in view and 'ACTION_CANCEL -> { drag.cancel(); position() }' in view
assert 'is FloatingDrag.Release.Save -> if (owns()) { moves.floatingAnchor = release.anchor' in view and 'if (switched) drag.cancel()' in view
assert 'area = null; actualBox = null; drag.cancel()' in view and 'fun interrupt() { cancel(); ignored = true }' in place
assert 'setOnClickListener { if (actions.canMove()) actions.reset() }' in surface and 'ViewCompat.addAccessibilityAction' in surface
assert 'floatingLayout.edit { putInt("x", value.x.coerceIn(0, 1000)); putInt("y", value.y.coerceIn(0, 1000)) }' in moves
assert 'if (owns() && phase == SpeechPhase.Idle) ime.beginSpeech()' in view and view.count('ime.beginSpeech()') == 1
assert 'getChildAt(0).alpha = alpha' in surface and 'handleFace.background.alpha' in surface and 'activeSurface.background.alpha' in surface
assert 'pill.floatingOpacity(if (placement != null) moves.floatingOpacity else 100)' in collapsed and 'background?.alpha' in pill
assert 'FloatingSurface(context, FloatingSurface.Actions(' in view and 'FloatingSurface(it)' in preview and 'check(actions == null)' in surface and 'scope.between(this, (cancel as ViewGroup).getChildAt(0), (done as ViewGroup).getChildAt(0))' in surface
assert 'sizing' in collapsed and 'PillPlacement.place(a,height,min,x,y,width)' in collapsed
print('Floating control bindings: owner IME, safe area/current composer margin, deliberate handle-only drag and exact persistence, minimum 48dp handle/control, surface-only opacity, no new capture or overlay.')
