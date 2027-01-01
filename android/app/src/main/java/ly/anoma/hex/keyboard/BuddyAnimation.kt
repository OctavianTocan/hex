package ly.anoma.hex.keyboard

import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RenderNode
import android.os.SystemClock
import ly.anoma.hex.own.BuddyArt
import ly.anoma.hex.own.BuddyMotion
import ly.anoma.hex.own.BuddyContact
import ly.anoma.hex.own.buddyContact
import ly.anoma.hex.own.BuddyPainter
import ly.anoma.hex.own.SceneMotionSetting
import ly.anoma.hex.own.TypingBuddy

/** Purely decorative key-down observer. A dedicated, non-interactive strip perch is the real home;
 * limbs/flight are drawn once in keyboard coordinates, without touching editor ownership or key hit targets. */
internal class BuddyAnimation(private val plane:KeyPlaneView,private val host:KeyboardView,private val buddy:TypingBuddy) {
    private val painter=BuddyPainter()
    private val perch=Rect();private val keyBounds=Rect();private val stage=Rect();private val previous=Rect();private val previousPerch=Rect()
    private var radius=0f;private var homeX=0f;private var homeY=0f;private var session=-1
    private var contact=BuddyContact.Flat
    private var previousHomeX=0f;private var previousHomeY=0f;private var previousRadius=0f;private var previousKeysTop=0
    private var requestedAt=Long.MAX_VALUE
    private var sampledAt=-1L
    private var revisionAt=-1L
    private var actorRevision=0L
    private var markRevision=0L
    private var actorNode:RenderNode?=null
    private var markNode:RenderNode?=null
    private var cachedActor=Long.MIN_VALUE
    private var cachedMarks=Long.MIN_VALUE
    private var hardwareFailed=false
    private var renderFailed=false
    private var dirty=true
    private var active=false
    private var yielding=false
    private var deletingGesture=false
    private var moving=SceneMotionSetting.enabled(plane.context)
    private val policy=SceneMotionSetting(plane.context) {
        val updated=SceneMotionSetting.enabled(plane.context)
        if(moving!=updated){moving=updated;clear()}
        host.invalidate()
    }
    private val frame=Runnable {
        requestedAt=Long.MAX_VALUE
        if(allowed()){sampledAt=SystemClock.uptimeMillis();host.invalidate()}
        else {
            clear()
            // A privacy/toolbar transition can happen without a key redraw.
            // Remove the previously composed display list from a still-shown view.
            if(host.isAttachedToWindow&&host.isShown)host.invalidate()
        }
    }
    fun attach(){policy.start()}
    fun detach(){policy.stop();clear()}
    private fun allowed()=!renderFailed&&host.isShown&&host.isAttachedToWindow&&plane.isShown&&plane.isAttachedToWindow&&
        plane.ime.engine.companionField()&&!plane.emojiOpen&&!plane.searching&&host.buddyPerch(perch)
    private fun geometry():Boolean {
        if(!allowed())return false
        // The anchor is an actual reserved strip cell. Clip limbs to the visible keyboard plane; never to the host app.
        stage.set(minOf(plane.left,perch.left),perch.top,maxOf(plane.right,perch.right),plane.bottom)
        if(stage.width()<1||stage.height()<1||perch.width()<1||perch.height()<1)return false
        val kind=buddy.artwork?:return false
        radius=BuddyArt.restRadius(kind,perch.width().toFloat(),perch.height().toFloat())
        homeX=perch.exactCenterX();homeY=BuddyArt.restCenterY(kind,perch.top.toFloat(),perch.height().toFloat(),radius)
        if(previous!=stage||previousPerch!=perch||previousKeysTop!=plane.top||session!=plane.ime.editorSession||radius!=previousRadius||homeX!=previousHomeX||homeY!=previousHomeY){
            painter.clear();dirty=true;cachedActor=Long.MIN_VALUE;cachedMarks=Long.MIN_VALUE
            sampledAt=SystemClock.uptimeMillis()
            previous.set(stage);previousPerch.set(perch);previousKeysTop=plane.top;session=plane.ime.editorSession;previousRadius=radius;previousHomeX=homeX;previousHomeY=homeY
        }
        active=radius>0;return active
    }
    private fun schedule(delay:Long){
        if(delay<0)return
        val now=SystemClock.uptimeMillis();val pace=host.companionCadence(delay);val at=now+pace
        if(requestedAt<=at)return
        host.removeCallbacks(frame);requestedAt=at;host.postOnAnimationDelayed(frame,pace.coerceAtLeast(0L))
    }
    private fun sampleKey(key:KeyCap):Boolean{
        if(!geometry()){clear();return false}
        if(!moving||plane.busyBuddyGesture())return false
        // The first actual key after a ruler closed must not be erased by the next draw.
        if(yielding){
            yielding=false;deletingGesture=false;painter.clear()
            cachedActor=Long.MIN_VALUE;cachedMarks=Long.MIN_VALUE;dirty=true
        }
        keyBounds.set(key.paddingLeft,key.paddingTop,key.width-key.paddingRight,key.height-key.paddingBottom)
        if(keyBounds.width()<=0||keyBounds.height()<=0)return false
        host.offsetDescendantRectToMyCoords(key,keyBounds)
        contact=buddyContact(key.shape,host.paints.silhouette,host.paints.borders,host.paints.round)
        return true
    }
    private fun capX()=keyBounds.exactCenterX().coerceIn(stage.left+radius*.24f,stage.right-radius*.24f)
    private fun capY()=keyBounds.exactCenterY().coerceIn(stage.top+radius*.30f,stage.bottom-radius*.35f)
    private fun markY()=contact.markY(keyBounds.top.toFloat(),keyBounds.height().toFloat(),radius).coerceIn(stage.top+radius*.3f,stage.bottom-radius*.35f)
    private fun markRoom()=contact.halfWidth(keyBounds.width().toFloat(),keyBounds.height().toFloat(),radius)
    private fun change(){sampledAt=SystemClock.uptimeMillis();dirty=true;host.invalidate();schedule(20L)}
    fun touch(key:KeyCap){
        if(!sampleKey(key))return
        // Like the reference, strike the actual cap; a small stamp appears lower on it.
        painter.tapKey(buddy,capX(),capY(),markY(),markRoom(),homeX,homeY,radius,SystemClock.uptimeMillis(),plane.top.toFloat())
        change()
    }
    fun deleteDown(key:KeyCap){
        if(!sampleKey(key))return
        painter.beginDelete(buddy,capX(),capY(),markY(),markRoom(),homeX,homeY,radius,SystemClock.uptimeMillis(),plane.top.toFloat())
        change()
    }
    fun deleteRepeat(key:KeyCap){
        if(!sampleKey(key))return
        if(painter.repeatDelete(buddy,capX(),capY(),markY(),markRoom(),homeX,homeY,radius,SystemClock.uptimeMillis(),plane.top.toFloat()))change()
    }
    fun deleteReleased(){
        if(painter.releaseDelete(SystemClock.uptimeMillis()))change()
    }
    fun draw(canvas:Canvas){
        if(!geometry()){clear();return}
        val now=SystemClock.uptimeMillis()
        val busy=plane.busyBuddyGesture()
        val erasing=busy&&plane.buddyDeleteGesture()
        if(yielding!=busy||deletingGesture!=erasing){
            yielding=busy;deletingGesture=erasing
            painter.clear();cachedActor=Long.MIN_VALUE;cachedMarks=Long.MIN_VALUE;dirty=true;sampledAt=now
            host.removeCallbacks(frame);requestedAt=Long.MAX_VALUE
        }
        if(!moving&&requestedAt!=Long.MAX_VALUE){
            painter.clear();host.removeCallbacks(frame);requestedAt=Long.MAX_VALUE;dirty=true;sampledAt=now
        }
        if(sampledAt<0)sampledAt=now
        val sample=sampledAt
        // A buddy's frame clock is separate from the keyboard's key/gesture draw clock.
        // Steady little stamps are one display list; articulated body/effects another. They
        // change at different times. Ordinary redraws from key feedback or an
        // independent moving background do not advance the companion clock;
        // only its own requested frame or a new physical tap changes the pose.
        if(canvas.isHardwareAccelerated&&!hardwareFailed){
            try {
                val actor=actorNode?:RenderNode("H4X companion body").also{actorNode=it}
                // Key feedback and scene frames may redraw the view between
                // two companion samples. Don't walk its footprint ring again.
                if(dirty||revisionAt!=sample){
                    actorRevision=if(yielding)if(deletingGesture)-3L else -4L else painter.actorRevision(buddy,sample,moving)
                    markRevision=if(yielding)0L else painter.markRevision(sample,moving)
                    revisionAt=sample
                }
                val actorSample=actorRevision
                if(dirty||actorSample!=cachedActor||!actor.hasDisplayList()){
                    record(actor,sample,BuddyMotion.Layer.ACTOR);cachedActor=actorSample
                }
                val markSample=markRevision
                val marks=if(markSample==0L){
                    if(cachedMarks!=0L)markNode?.discardDisplayList()
                    cachedMarks=0L;null
                }else {
                    val layer=markNode?:RenderNode("H4X companion key marks").also{markNode=it}
                    if(markSample!=cachedMarks||!layer.hasDisplayList()){
                        record(layer,sample,BuddyMotion.Layer.MARKS);cachedMarks=markSample
                    }
                    layer
                }
                dirty=false
                val save=canvas.save()
                try {
                    canvas.translate(stage.left.toFloat(),stage.top.toFloat())
                    if(marks!=null)canvas.drawRenderNode(marks)
                    canvas.drawRenderNode(actor)
                } finally {canvas.restoreToCount(save)}
                if(moving&&!yielding&&requestedAt==Long.MAX_VALUE)schedule(painter.nextFrame(buddy,now))
                return
            } catch(_:RuntimeException){
                hardwareFailed=true;actorNode=null;markNode=null;dirty=true
            }
        }
        try {
            render(canvas,sample)
            if(moving&&!yielding&&requestedAt==Long.MAX_VALUE)schedule(painter.nextFrame(buddy,now))
        } catch (_:RuntimeException){
            // A decorative effect must never take down the IME. If even ordinary Canvas
            // drawing is unavailable, release the reserved cell for this view; a recreated
            // keyboard can try again. No editor contents leave this renderer.
            renderFailed=true;clear();host.companionUnavailable()
        }
    }
    private fun record(node:RenderNode,now:Long,layer:BuddyMotion.Layer){
        node.setPosition(0,0,stage.width(),stage.height())
        val buffer=node.beginRecording(stage.width(),stage.height())
        try {buffer.translate(-stage.left.toFloat(),-stage.top.toFloat());render(buffer,now,layer)}
        finally {node.endRecording()}
    }
    private fun render(canvas:Canvas,now:Long,layer:BuddyMotion.Layer=BuddyMotion.Layer.ALL){
        if(yielding){
            if(layer!=BuddyMotion.Layer.MARKS)painter.perch(canvas,buddy,perch.left.toFloat(),perch.top.toFloat(),
                perch.right.toFloat(),perch.bottom.toFloat(),homeX,homeY,radius,if(deletingGesture).86f else 0f)
            return
        }
        painter.drawKeyboard(canvas,buddy,stage.left.toFloat(),stage.top.toFloat(),stage.right.toFloat(),stage.bottom.toFloat(),
            plane.top.toFloat(),perch.left.toFloat(),perch.right.toFloat(),homeX,homeY,radius,now,moving,layer)
    }
    fun clear(){
        if(!active&&requestedAt==Long.MAX_VALUE&&previous.isEmpty)return
        actorNode?.discardDisplayList();markNode?.discardDisplayList()
        cachedActor=Long.MIN_VALUE;cachedMarks=Long.MIN_VALUE
        painter.clear();keyBounds.setEmpty();previous.setEmpty();previousPerch.setEmpty();session=-1;sampledAt=-1L;revisionAt=-1L;active=false;yielding=false;deletingGesture=false;dirty=true
        host.removeCallbacks(frame);requestedAt=Long.MAX_VALUE
    }
}
