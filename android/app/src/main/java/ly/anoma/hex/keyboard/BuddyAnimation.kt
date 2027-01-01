package ly.anoma.hex.keyboard

import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RenderNode
import android.os.SystemClock
import ly.anoma.hex.own.BuddyArt
import ly.anoma.hex.own.BuddyPainter
import ly.anoma.hex.own.SceneMotionSetting
import ly.anoma.hex.own.TypingBuddy

/** Purely decorative key-down observer. A dedicated, non-interactive strip perch is the real home;
 * limbs/flight are drawn once in keyboard coordinates, without touching editor ownership or key hit targets. */
internal class BuddyAnimation(private val plane:KeyPlaneView,private val host:KeyboardView,private val buddy:TypingBuddy) {
    private val painter=BuddyPainter()
    private val perch=Rect();private val keyBounds=Rect();private val stage=Rect();private val previous=Rect();private val previousPerch=Rect()
    private var radius=0f;private var homeX=0f;private var homeY=0f;private var session=-1
    private var previousHomeX=0f;private var previousHomeY=0f;private var previousRadius=0f;private var previousKeysTop=0
    private var requestedAt=Long.MAX_VALUE
    private var node:RenderNode?=null
    private var hardwareFailed=false
    private var renderFailed=false
    private var dirty=true
    private var active=false
    private var moving=SceneMotionSetting.enabled(plane.context)
    private val policy=SceneMotionSetting(plane.context) {
        val updated=SceneMotionSetting.enabled(plane.context)
        if(moving!=updated){moving=updated;clear()}
        host.invalidate()
    }
    private val frame=Runnable {
        requestedAt=Long.MAX_VALUE
        if(allowed()){dirty=true;host.invalidate()}else clear()
    }
    fun attach(){policy.start()}
    fun detach(){policy.stop();clear()}
    private fun allowed()=!renderFailed&&host.isShown&&host.isAttachedToWindow&&plane.isShown&&plane.isAttachedToWindow&&
        plane.ime.engine.measureField()&&!plane.emojiOpen&&!plane.searching&&!plane.ime.engine.swiping&&host.buddyPerch(perch)&&!plane.busyBuddyGesture()
    private fun geometry():Boolean {
        if(!allowed())return false
        // The anchor is an actual reserved strip cell. Clip limbs to the visible keyboard plane; never to the host app.
        stage.set(minOf(plane.left,perch.left),perch.top,maxOf(plane.right,perch.right),plane.bottom)
        if(stage.width()<1||stage.height()<1||perch.width()<1||perch.height()<1)return false
        val kind=buddy.artwork?:return false
        radius=BuddyArt.restRadius(kind,perch.width().toFloat(),perch.height().toFloat())
        homeX=perch.exactCenterX();homeY=BuddyArt.restCenterY(kind,perch.top.toFloat(),perch.height().toFloat(),radius)
        if(previous!=stage||previousPerch!=perch||previousKeysTop!=plane.top||session!=plane.ime.editorSession||radius!=previousRadius||homeX!=previousHomeX||homeY!=previousHomeY){
            painter.clear();dirty=true
            previous.set(stage);previousPerch.set(perch);previousKeysTop=plane.top;session=plane.ime.editorSession;previousRadius=radius;previousHomeX=homeX;previousHomeY=homeY
        }
        active=radius>0;return active
    }
    private fun schedule(delay:Long){
        if(delay<0)return
        val now=SystemClock.uptimeMillis();val at=now+delay
        if(requestedAt<=at)return
        host.removeCallbacks(frame);requestedAt=at;host.postDelayed(frame,delay.coerceAtLeast(0L))
    }
    fun touch(key:KeyCap){
        if(!geometry()||!moving){clear();return}
        keyBounds.set(key.paddingLeft,key.paddingTop,key.width-key.paddingRight,key.height-key.paddingBottom)
        if(keyBounds.width()<=0||keyBounds.height()<=0)return
        host.offsetDescendantRectToMyCoords(key,keyBounds)
        val x=keyBounds.exactCenterX().coerceIn(stage.left+radius*.24f,stage.right-radius*.24f)
        val y=keyBounds.exactCenterY().coerceIn(stage.top+radius*.30f,stage.bottom-radius*.35f)
        // Like the reference, the stroke actually strikes the cap, then leaves a small stamp
        // low on it. Repeated taps stagger stamps within the cap instead of obscuring letters.
        val markY=(keyBounds.top+keyBounds.height()*.82f).coerceIn(stage.top+radius*.3f,stage.bottom-radius*.35f)
        val now=SystemClock.uptimeMillis()
        painter.tapKey(buddy,x,y,markY,keyBounds.width()*.5f,homeX,homeY,radius,now);dirty=true;host.invalidate();schedule(20L)
    }
    fun draw(canvas:Canvas){
        if(!geometry()){clear();return}
        val now=SystemClock.uptimeMillis()
        if(!moving&&requestedAt!=Long.MAX_VALUE){
            painter.clear();host.removeCallbacks(frame);requestedAt=Long.MAX_VALUE;dirty=true
        }
        // A buddy's frame clock is separate from the keyboard's key/gesture draw clock. Reuse
        // the display list for unchanged animation samples; never force another backdrop layer.
        if(canvas.isHardwareAccelerated&&!hardwareFailed){
            try {
                val layer=node?:RenderNode("H4X typing companion").also{node=it}
                if(dirty||!layer.hasDisplayList()){
                    layer.setPosition(0,0,stage.width(),stage.height())
                    val buffer=layer.beginRecording(stage.width(),stage.height())
                    try {
                        buffer.translate(-stage.left.toFloat(),-stage.top.toFloat())
                        render(buffer,now)
                    } finally {layer.endRecording()}
                    dirty=false
                }
                val save=canvas.save()
                try {canvas.translate(stage.left.toFloat(),stage.top.toFloat());canvas.drawRenderNode(layer)}
                finally {canvas.restoreToCount(save)}
                if(moving)schedule(painter.nextFrame(buddy,now))
                return
            } catch(_:RuntimeException){
                hardwareFailed=true;node=null;dirty=true
            }
        }
        try {
            render(canvas,now)
            if(moving)schedule(painter.nextFrame(buddy,now))
        } catch (_:RuntimeException){
            // A decorative effect must never take down the IME. If even ordinary Canvas
            // drawing is unavailable, release the reserved cell for this view; a recreated
            // keyboard can try again. No editor contents leave this renderer.
            renderFailed=true;clear();host.companionUnavailable()
        }
    }
    private fun render(canvas:Canvas,now:Long){
        painter.drawKeyboard(canvas,buddy,stage.left.toFloat(),stage.top.toFloat(),stage.right.toFloat(),stage.bottom.toFloat(),
            plane.top.toFloat(),perch.left.toFloat(),perch.right.toFloat(),homeX,homeY,radius,now,moving)
    }
    fun clear(){
        if(!active&&requestedAt==Long.MAX_VALUE&&previous.isEmpty)return
        painter.clear();keyBounds.setEmpty();previous.setEmpty();previousPerch.setEmpty();session=-1;active=false;dirty=true
        node?.discardDisplayList()
        host.removeCallbacks(frame);requestedAt=Long.MAX_VALUE
    }
}
