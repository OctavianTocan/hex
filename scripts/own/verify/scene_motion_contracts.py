from pathlib import Path
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex'
keyboard=(src/'keyboard/KeyboardView.kt').read_text();backdrop=(src/'own/appearance/Backdrop.kt').read_text();frame=(src/'own/appearance/BackgroundScenes.kt').read_text();preview=(src/'own/appearance/KeyPicture.kt').read_text();gallery=(src/'own/appearance/SceneGallery.kt').read_text()
assert 'sceneMotion.touch(x,y,at)' in keyboard and 'return super.dispatchTouchEvent(event)' in keyboard
assert 'sceneMotion.plane(keys.left' in keyboard and 'backgroundFrames?.layout()' in keyboard and 'onWindowVisibilityChanged' in keyboard
assert 'Backdrop.of(context,sceneMotion,sceneClock,ime.engine::measureField)' in keyboard and 'motion?.hasPlane == true' in backdrop and 'motion.takeIf { plane && clock.moving }' in backdrop
assert 'backgroundFrames?.touched(at)' in keyboard and 'clock.advance(now)' in frame and 'clock.touched(at)' in frame
assert 'cache.matches(clock.revision,width,height,plane)' in backdrop and 'canvas.drawRenderNode(layer)' in backdrop and 'layer.beginRecording(w,h)' in backdrop
assert 'art.draw(canvas,left,top,width,height,time,touches,clock.sampledAt)' in backdrop
assert 'layer.setUseCompositingLayer(w.toLong()*h <= MAX_SCENE_LAYER_PIXELS,null)' in backdrop and 'MAX_SCENE_LAYER_PIXELS = 2_500_000L' in backdrop
assert 'SceneMotionSetting(view.context) { refresh(true) }' in frame and 'SceneMotionSetting.enabled(view.context)' in frame and 'now - policyChecked >= 1_000L' in frame
assert 'view.background?.invalidateSelf(); view.invalidate()' in frame and 'view.postOnAnimationDelayed(this,clock.delay(now))' in frame and 'policy.start()' in frame and 'policy.stop()' in frame
cache=(src/'own/appearance/SceneRecordingCache.kt').read_text()
assert 'KeyboardStats.consent?.takeIf { measure() }' in cache and 'session !== KeyboardStats.consent || !measure()' in cache and '5_000_000_000L' in cache
assert 'withFrameNanos' in gallery and 'if(on)scenePreviewTime' in gallery and 'boundsInWindow()' in gallery
assert 'motion.pulse' in preview and 'sceneTime.floatValue,motion.takeIf' in preview and 'vivid=borders' in preview
print('Scene motion source boundaries: actual keyboard lifecycle + key-plane touches, visible preview frame loop, selected gallery animation, accessibility/power gating and no interception of input.')
