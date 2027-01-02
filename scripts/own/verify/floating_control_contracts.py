from pathlib import Path
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex'
view=(src/'keyboard/FloatingDictation.kt').read_text();surface=(src/'keyboard/FloatingSurface.kt').read_text();preview=(src/'own/motion/MotionPage.kt').read_text();place=(src/'keyboard/FloatingPlacement.kt').read_text();moves=(src/'own/motion/Moves.kt').read_text();collapsed=(src/'keyboard/MovingPill.kt').read_text();pill=(src/'keyboard/VoicePill.kt').read_text();strip=(src/'keyboard/StripView.kt').read_text();keyboard=(src/'keyboard/KeyboardView.kt').read_text()
assert 'isTouchable = true; isOutsideTouchable = false; isTouchModal = false' in view and 'PopupWindow(content' in view
assert 'animationStyle = 0; enterTransition = null; exitTransition = null' in view and 'target.animate().alpha(1f).setDuration(150)' in surface
assert 'ime.isInputViewShown && !ime.isFullscreenMode && ime.currentInputConnection != null && ime.engine.mayReadAloud' in view
assert 'session == ime.editorSession' in view and 'connection === ime.currentInputConnection' in view
assert 'safeDisplay(context, host, mask = mask)' in view and 'WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()' in view
compat=(src/'PlatformCompat.kt').read_text()
assert 'if (Build.VERSION.SDK_INT >= 30)' in compat and 'currentWindowMetrics' in compat and 'display.getRealSize(real)' in compat
assert 'WindowInsetsCompat.Type.mandatorySystemGestures()' in view and 'FloatingViewport.of(' in view
assert 'val screen = PillPlacement.Area(left, top, right - left, bottom - top)' in place
assert 'if (position.fullScreen) position.anchor.fit(screen' in place and 'host.y - composerGap' in place
assert 'area = viewport.screen' in view and 'viewport.fit(chosen, wanted, height, minimum) ?: return dismiss()' in view
assert 'dragOrigin = screenAnchor()' in view and 'area != viewport.screen && pressed != null' in view
assert 'FloatingLook.minimum(size, active)' in view and 'FloatingLook.wanted(size, moves.floatingWidth, active)' in view and 'if (active) 2 * side(size, true) + 48 else side(size, false)' in place
assert 'addView(mic, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))' in surface and 'val SIZE = 100..200' in place and 'DEFAULT_SIZE = 155' in place and 'default = ly.anoma.hex.keyboard.FloatingLook.DEFAULT_SIZE' in preview
assert 'movable(mic, true)' in surface and 'movable(well, false)' in surface and 'handleFace' not in surface and 'resetHandle' not in surface
assert 'setOnTouchListener { view, event ->' in surface and 'val consumed=act.touch(view,event,micBody)' in surface and 'consumed&&micBody&&phase==SpeechPhase.Idle&&event.actionMasked==MotionEvent.ACTION_DOWN' in surface and 'touch = ::moveBody' in view and 'if (!owns()) { cancelGesture(); return false }' in view
assert 'FloatingLook.holdWait(ViewConfiguration.getLongPressTimeout().toLong())' in view and 'host.postDelayed(hold, wait)' in view and 'if (crossed) tap = false' in place and 'wait <= 300L && at - downAt >= minOf(90L, wait)' in place
assert 'ACTION_POINTER_DOWN -> { cancelGesture(); position() }' in view and 'ACTION_CANCEL -> { cancelGesture(); position() }' in view
assert 'is FloatingDrag.Release.Save -> if (owns()) { savePosition(FloatingPosition(release.anchor, fullScreen = true)); position() }' in view and 'if(switched&&!(phase==SpeechPhase.Idle&&next!=SpeechPhase.Idle&&voiceHold.inFlight))cancelGesture()' in view and 'if(next==SpeechPhase.Transcribing&&voiceHold.inFlight)cancelGesture()' in view
assert 'FloatingDrag.Release.Tap -> if (micBody && owns() && phase == SpeechPhase.Idle) view.performClick()' in view and 'if (start != null && !held && tap) Release.Tap' in place
assert 'area = null; actualBox = null' in view and 'host.removeCallbacks(hold)' in view and 'ViewCompat.addAccessibilityAction' in surface and 'act.reset()' in surface
assert 'putInt("x", value.anchor.x.coerceIn(0, 1000))' in moves and 'putInt("y", value.anchor.y.coerceIn(0, 1000))' in moves
assert 'floatingLayout.getBoolean("screenAnchor", false)' in moves and 'putBoolean("screenAnchor", value.fullScreen)' in moves
assert 'moves.floatingPosition = FloatingPosition.DEFAULT' in view and 'FloatingPosition.DEFAULT' in preview
assert 'if (owns() && phase == SpeechPhase.Idle) ime.beginSpeech()' in view and view.count('ime.beginSpeech()') == 2 and 'if(!owns()||phase!=SpeechPhase.Idle){voiceHold.started(false);return}' in view and 'voiceHold.started(ime.beginSpeech())' in view
assert 'getChildAt(0).alpha = alpha' in surface and 'rail.background.alpha' in surface
assert 'pill.floatingOpacity(if (placement != null) moves.floatingOpacity else 100)' in collapsed and 'background?.alpha' in pill
assert 'FloatingSurface(context, FloatingSurface.Actions(' in view and 'FloatingSurface(it)' in preview and 'check(actions == null)' in surface and 'scope.between(this, (cancel as ViewGroup).getChildAt(0), (done as ViewGroup).getChildAt(0))' in surface
assert 'sizing' in collapsed and 'PillPlacement.place(a,height,min,x,y,width)' in collapsed
assert '!popup.isShowing || !content.isAttachedToWindow || !owns() -> FloatingPresentation.Hidden' in view
assert 'setOnDismissListener { report(FloatingPresentation.Hidden); cancelGesture() }' in view and 'popup.dismiss() }; report(FloatingPresentation.Hidden)' in view
assert 'FloatingDictation(this, ime, ::floatingChanged, global=' in keyboard and 'if (!isVisible) {floating?.dismiss()' in keyboard
assert 'floating.replaces(idle)' in strip and 'floatingRecording() || idleMicReplaced() -> GONE' in strip
assert 'val idleHex = if (floating.replaces(idle)) 0' in strip and "Keep the system's chip capacity conservative" in strip
assert '!strip.interactingMic' in keyboard and 'host.refreshFloating()' in strip
assert 'scope.suspendDrawing()' in strip and 'if (floatingRecording()) return' in strip
assert 'Keep the ordinary suggestion/tools row' in keyboard and 'private fun ordinaryRowVisible() = idle || floatingRecording()' in strip and 'live.clear()' in keyboard and 'if (floatingRecording) floating?.level(value) else' in keyboard
assert 'if (phase == SpeechPhase.Transcribing) live.think()' in keyboard and 'lastSpeechWords' in keyboard
assert 'if (active) 48 else scale(48, size)' in place and 'if (active) 48 else scale(52, size)' in place
assert 'FloatingLook.height(size, active)' in view and 'FloatingLook.height(size, recording)' in preview
assert 'addView(well, LinearLayout.LayoutParams(0, -1, 1f))' in surface and 'addView(cancel, LinearLayout.LayoutParams(dp(48), -1))' in surface
assert 'retireFinishHold = done.voiceClick(hold = actions.finishChange, holds = actions.canFinish, action = actions.finish)' in surface
assert 'retireFinishHold?.invoke(); cancel.isPressed = false' in surface
assert 'return { removeCallbacks(held); isPressed = false }' in (src/'keyboard/VoiceBarView.kt').read_text()
assert 'if (canFinish()) ime.finishAsChange()' in view and 'if (canCollapse()) ime.collapseKeys(stays = true)' in view
print('Floating body bindings: actual attached IME owner, full safe-display movement with legacy default, deliberate grab/drag or one short tap, cancelled no-save, fixed compact active rail and independent idle size, matching one live phase controls/animation with native fallback, held native gestures and alternate Finish action preserved, opacity, no new capture or overlay.')
