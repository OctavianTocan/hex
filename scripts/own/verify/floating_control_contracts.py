from pathlib import Path
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex'
view=(src/'keyboard/FloatingDictation.kt').read_text();surface=(src/'keyboard/FloatingSurface.kt').read_text();preview=(src/'own/motion/MotionPage.kt').read_text();place=(src/'keyboard/FloatingPlacement.kt').read_text();moves=(src/'own/motion/Moves.kt').read_text();collapsed=(src/'keyboard/MovingPill.kt').read_text();pill=(src/'keyboard/VoicePill.kt').read_text();strip=(src/'keyboard/StripView.kt').read_text();keyboard=(src/'keyboard/KeyboardView.kt').read_text()
assert 'isTouchable = true; isOutsideTouchable = false; isTouchModal = false' in view and 'PopupWindow(content' in view
assert 'animationStyle = 0; enterTransition = null; exitTransition = null' in view and 'target.animate().alpha(1f).setDuration(150)' in surface
assert 'ime.isInputViewShown && !ime.isFullscreenMode && ime.currentInputConnection != null && ime.engine.mayReadAloud' in view
assert 'session == ime.editorSession' in view and 'connection === ime.currentInputConnection' in view
assert 'currentWindowMetrics' in view and 'WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()' in view
assert 'bottom = where[1] - dp(52)' in view and 'PillPlacement.Area(left, top, right - left, bottom - top)' in view
assert '(drag.draft ?: moves.floatingAnchor).fit(available, wanted, height, minimum) ?: return dismiss()' in view
assert 'FloatingLook.minimum(size, active)' in view and 'FloatingLook.wanted(size, moves.floatingWidth, active)' in view and 'if (active) 2 * it + 48 else it' in place
assert 'FrameLayout.LayoutParams(side, side, Gravity.CENTER)' in surface and 'val SIZE = 100..200' in place and 'DEFAULT_SIZE = 155' in place and 'default = ly.anoma.hex.keyboard.FloatingLook.DEFAULT_SIZE' in preview
assert 'movable(mic, true)' in surface and 'movable(well, false)' in surface and 'handleFace' not in surface and 'resetHandle' not in surface
assert 'setOnTouchListener { view, event -> act.touch(view, event, micBody) }' in surface and 'touch = ::moveBody' in view and 'if (!owns()) { cancelGesture(); return false }' in view
assert 'ViewConfiguration.getLongPressTimeout()' in view and 'host.postDelayed(hold, wait)' in view and 'if (!held && crossed) { cancel(); return false }' in place
assert 'ACTION_POINTER_DOWN -> { cancelGesture(); position() }' in view and 'ACTION_CANCEL -> { cancelGesture(); position() }' in view
assert 'is FloatingDrag.Release.Save -> if (owns()) { moves.floatingAnchor = release.anchor' in view and 'if (switched) cancelGesture()' in view
assert 'FloatingDrag.Release.Tap -> if (micBody && owns() && phase == SpeechPhase.Idle) view.performClick()' in view and 'if (start != null && !held && tap) Release.Tap' in place
assert 'area = null; actualBox = null' in view and 'host.removeCallbacks(hold)' in view and 'ViewCompat.addAccessibilityAction' in surface and 'act.reset()' in surface
assert 'floatingLayout.edit { putInt("x", value.x.coerceIn(0, 1000)); putInt("y", value.y.coerceIn(0, 1000)) }' in moves
assert 'if (owns() && phase == SpeechPhase.Idle) ime.beginSpeech()' in view and view.count('ime.beginSpeech()') == 1
assert 'getChildAt(0).alpha = alpha' in surface and 'activeSurface.background.alpha' in surface
assert 'pill.floatingOpacity(if (placement != null) moves.floatingOpacity else 100)' in collapsed and 'background?.alpha' in pill
assert 'FloatingSurface(context, FloatingSurface.Actions(' in view and 'FloatingSurface(it)' in preview and 'check(actions == null)' in surface and 'scope.between(this, (cancel as ViewGroup).getChildAt(0), (done as ViewGroup).getChildAt(0))' in surface
assert 'sizing' in collapsed and 'PillPlacement.place(a,height,min,x,y,width)' in collapsed
assert 'report(popup.isShowing && owns())' in view and 'setOnDismissListener { report(false); cancelGesture() }' in view and 'popup.dismiss() }; report(false)' in view
assert 'FloatingDictation(this, ime, strip::floatingMic)' in keyboard and 'if (!isVisible) floating?.dismiss()' in keyboard
assert 'FloatingMic.replaces(idle, floatingVisible)' in strip and '!idle -> VISIBLE' in strip and 'idleMicReplaced() -> GONE' in strip
assert 'val idleHex = if (idleMicReplaced()) 0' in strip and "Keep the system's chip capacity conservative" in strip and 'if (idleMicReplaced()) cancelGestures()' in strip
print('Floating body bindings: actual owner IME and safe composer area, held-body move or one short tap, cancelled no-save, minimum 48dp, default 155%/100–200% range, single idle mic only after successful placement, no separate popup window transitions, active controls intact, surface-only opacity, no new capture or overlay.')
