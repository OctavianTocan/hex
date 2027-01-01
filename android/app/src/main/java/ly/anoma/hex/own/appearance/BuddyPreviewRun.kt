package ly.anoma.hex.own

import android.graphics.Canvas

/** Synthetic settings actions use the same timed artwork as real key presses, never the microphone or editor. */
internal class BuddyPreviewRun {
    private val painter=BuddyPainter()
    private var seen=-1
    private var width=0f;private var height=0f
    private var priorLeft=0f;private var priorTop=0f
    private var priorHomeX=0f;private var priorHomeY=0f;private var priorRadius=0f
    private var placed=false
    fun reset(pulse:Int){painter.clear();seen=pulse}
    private fun place(left:Float,right:Float,high:Float,keyTop:Float,homeX:Float,homeY:Float,radius:Float,pulse:Int){
        val changed=width!=right-left||height!=high||priorLeft!=left||priorTop!=keyTop||priorHomeX!=homeX||priorHomeY!=homeY||priorRadius!=radius
        if(placed&&changed)reset(pulse)
        width=right-left;height=high;priorLeft=left;priorTop=keyTop;priorHomeX=homeX;priorHomeY=homeY;priorRadius=radius;placed=true
    }
    fun keyboard(canvas:Canvas,buddy:TypingBuddy,left:Float,right:Float,high:Float,keyTop:Float,perchWidth:Float,homeX:Float,homeY:Float,radius:Float,
                 targetX:Float?,targetY:Float?,markY:Float?,halfWidth:Float?,pulse:Int,pressedAt:Long,time:Long,animate:Boolean,greeting:Float){
        // Both actual and preview keyboards discard old physical contact points
        // on a relayout. The next actual synthetic sample lands at its new cap.
        place(left,right,high,keyTop,homeX,homeY,radius,pulse)
        if(animate&&greeting<1f){
            painter.greet(canvas,buddy,homeX-perchWidth*.5f,0f,homeX+perchWidth*.5f,keyTop,homeX,homeY,radius,greeting);return
        }
        if(!animate){painter.clear();seen=pulse}
        if(animate&&pulse>0&&pulse!=seen&&targetX!=null&&targetY!=null&&markY!=null&&halfWidth!=null){
            seen=pulse;painter.tapKey(buddy,targetX,targetY,markY,halfWidth,homeX,homeY,radius,pressedAt,keyTop)
        }
        painter.drawKeyboard(canvas,buddy,left,0f,right,high,keyTop,homeX-perchWidth*.5f,homeX+perchWidth*.5f,homeX,homeY,radius,time,animate)
    }
    fun gallery(canvas:Canvas,buddy:TypingBuddy,wide:Float,high:Float,time:Long,selected:Boolean,animate:Boolean,restSleep:Float,restBlink:Float,base:Int,quiet:Int,accent:Int){
        painter.habitat(canvas,buddy,wide,high,time,selected,animate,restSleep,restBlink,base,quiet,accent)
    }
}
