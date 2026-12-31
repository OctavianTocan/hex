package ly.anoma.hex.keyboard

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.PopupWindow
import androidx.core.view.ViewCompat
import ly.anoma.hex.R
import kotlin.math.abs
import kotlin.math.roundToInt

/** Put the *existing* collapsed bar in a window owned by the IME. Docking restores the original footprint;
 * while floating only the little bar can receive input. No overlay permission, second recorder or duplicate keys.
 * A failed window attachment falls back to the original dock. */
internal class MovingPill(private val host: VoiceBarView, private val pill: VoicePill, tools: View?,
                          private val feel: (ViewGroup, MotionEvent) -> Unit) {
    private val context = host.context
    private fun dp(n: Int) = (n*context.resources.displayMetrics.density).roundToInt()
    private val height = dp(VoicePill.HEIGHT) + (tools?.let { (it as ly.anoma.hex.own.EditingRow).rowHeight + dp(6) } ?: 0)
    private val min = dp(188)
    private val prefs = context.getSharedPreferences("collapsed_bar_geometry",0)
    private var placement: PillPlacement? = if (prefs.getBoolean("floating",false))
        PillPlacement(prefs.getFloat("x",.5f),prefs.getFloat("y",.8f),prefs.getFloat("w",.72f)) else null
    private val location = IntArray(2)
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val body = object : LinearLayout(context) {
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            // Delay ownership until a long press: regular taps, tool clicks and the side keys' own holds remain intact.
            if (e.actionMasked == MotionEvent.ACTION_DOWN) feel(this,e)
            val claimed = touch(e)
            if (claimed) return true
            val handled = super.dispatchTouchEvent(e)
            return handled || armed
        }
        fun cancelChildren() {
            val now = android.os.SystemClock.uptimeMillis()
            val e = MotionEvent.obtain(now,now,MotionEvent.ACTION_CANCEL,0f,0f,0)
            try { super.dispatchTouchEvent(e) } finally { e.recycle() }
        }
    }.apply {
        orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false
        if (tools != null) addView(tools,LinearLayout.LayoutParams(-1,(tools as ly.anoma.hex.own.EditingRow).rowHeight).apply { bottomMargin = dp(6) })
        addView(pill,LinearLayout.LayoutParams(-1,dp(VoicePill.HEIGHT)))
    }
    private val dock = View(context).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
    private val popup = PopupWindow(null,0,height,false).apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT)); isTouchable = true; isTouchModal = false
        isOutsideTouchable = false; inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
        setIsLaidOutInScreen(true); setIsClippedToScreen(true); animationStyle = 0
    }
    private val update = Runnable { position() }
    private var failed = false
    private var box: PillPlacement.Box? = null
    private var armed = false
    private var moving = false
    private var sizing = false
    private var ignoreUntilUp = false
    private var rawX = 0f; private var rawY = 0f
    private var dx = 0f; private var dy = 0f
    private var span = 0f
    private var firstBox: PillPlacement.Box? = null
    private val hold = Runnable {
        if (!armed || !popup.isShowing || pill.leaving) return@Runnable
        val b = box ?: return@Runnable
        val a = area() ?: return@Runnable
        body.cancelChildren(); armed = false; moving = true
        val w = if (placement == null) (a.w*.72f).coerceAtLeast(min.toFloat()).coerceAtMost(a.w.toFloat()) else b.w.toFloat()
        dx = ((rawX-b.x)/b.w).coerceIn(0f,1f)*w; dy = rawY-b.y
        ButtonFeel.hold(context)
        move(rawX-dx,rawY-dy,w)
    }
    init {
        host.addView(body,LinearLayout.LayoutParams(-1,height))
        pill.grip.setOnClickListener {
            if (floating) dock() else { val a=area() ?: return@setOnClickListener
                val b=box ?: return@setOnClickListener; move((a.x+(a.w*.14f)),b.y.toFloat(),a.w*.72f); save() }
        }
        fun action(id: Int, f: () -> Unit) { ViewCompat.addAccessibilityAction(pill.grip,context.getString(id)) { _,_ -> f(); true } }
        fun nudge(x: Int=0,y: Int=0,w: Int=0) { val b=box ?: return; val a=area() ?: return
            val width = if (placement == null) a.w*.72f else b.w.toFloat()
            move(b.x+dp(x).toFloat()-dp(w)/2f,b.y+dp(y).toFloat(),width+dp(w)); save() }
        action(R.string.pill_up) { nudge(y=-32) }; action(R.string.pill_down) { nudge(y=32) }
        action(R.string.pill_left) { nudge(x=-32) }; action(R.string.pill_right) { nudge(x=32) }
        action(R.string.pill_narrow) { nudge(w=-40) }; action(R.string.pill_wide) { nudge(w=40) }
        action(R.string.pill_dock) { dock() }
        host.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> schedule() }
    }
    val floating get() = placement != null && popup.isShowing
    fun schedule() { host.removeCallbacks(update); if (host.isAttachedToWindow && host.isShown && !failed) host.post(update) }
    private fun area(): PillPlacement.Area? {
        val bounds = context.getSystemService(WindowManager::class.java)?.currentWindowMetrics?.bounds ?: return null
        val bars = host.rootWindowInsets?.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val l = bounds.left+(bars?.left ?: 0)+dp(6); val r=bounds.right-(bars?.right ?: 0)-dp(6)
        val t = bounds.top+(bars?.top ?: 0)+dp(4); val bottom=bounds.bottom-(bars?.bottom ?: 0)-dp(4)
        return if (r-l>=dp(108) && bottom-t>=height) PillPlacement.Area(l,t,r-l,bottom-t) else null
    }
    private fun position() {
        if (!host.isShown || failed || host.width<=0 || host.height<=0) return
        val a = area() ?: return stop()
        host.getLocationOnScreen(location)
        val b = placement?.fit(a,height,min) ?: PillPlacement.Box(location[0]+host.paddingLeft,
            location[1]+host.paddingTop,(host.width-host.paddingLeft-host.paddingRight).coerceAtLeast(1),height)
        if (box == b && popup.isShowing) return
        try {
            if (popup.isShowing) popup.update(b.x,b.y,b.w,height)
            else {
                host.removeView(body); if(dock.parent == null)host.addView(dock,LinearLayout.LayoutParams(-1,height))
                popup.contentView = body; popup.width = b.w; popup.height = height
                popup.showAtLocation(host,Gravity.TOP or Gravity.LEFT,b.x,b.y)
            }
            box = b
        } catch (_: WindowManager.BadTokenException) { failed = true; stop() }
          catch (_: IllegalStateException) { failed = true; stop() }
    }
    private fun move(x: Float,y: Float,width: Float) {
        val a=area() ?: return
        val was=placement != null
        placement=PillPlacement.place(a,height,min,x,y,width); position()
        if (!was) { host.requestLayout(); host.requestApplyInsets() }
    }
    private fun save() {
        val p=placement
        prefs.edit().putBoolean("floating",p!=null).apply {
            if(p!=null)putFloat("x",p.x).putFloat("y",p.y).putFloat("w",p.width)
        }.apply()
    }
    private fun dock() { placement=null; position(); host.requestLayout(); host.requestApplyInsets(); save() }
    private fun touch(e: MotionEvent): Boolean {
        if (!popup.isShowing || pill.leaving) return false
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                clear(); rawX=e.rawX; rawY=e.rawY
                // The two end buttons already own long press. Middle actions still see ordinary taps.
                armed=e.y>=height-dp(VoicePill.HEIGHT) && e.x>dp(54) && e.x<body.width-dp(54)
                if(armed)body.postDelayed(hold,ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if(e.pointerCount!=2 || e.y<height-dp(VoicePill.HEIGHT) || !floating) return moving || sizing
                body.cancelChildren(); body.removeCallbacks(hold); armed=false; moving=false; sizing=true; ignoreUntilUp=true
                span=abs(e.getX(1)-e.getX(0)); firstBox=box; return true
            }
            MotionEvent.ACTION_MOVE -> {
                if(sizing && e.pointerCount==2) {
                    val b=firstBox ?: return true; val w=b.w + abs(e.getX(1)-e.getX(0)) - span
                    move(b.x+(b.w-w)/2f,b.y.toFloat(),w);return true
                }
                if(moving){move(e.rawX-dx,e.rawY-dy,box?.w?.toFloat() ?: return true);return true}
                if(armed && (abs(e.rawX-rawX)>slop || abs(e.rawY-rawY)>slop)) { armed=false;body.removeCallbacks(hold) }
            }
            MotionEvent.ACTION_POINTER_UP -> if(sizing){sizing=false;save(); return true}
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> {
                val claimed=moving || sizing || ignoreUntilUp
                if(claimed)save()
                clear();return claimed
            }
        }
        return moving || sizing || ignoreUntilUp
    }
    private fun clear(){body.removeCallbacks(hold);armed=false;moving=false;sizing=false;ignoreUntilUp=false;firstBox=null}
    fun stop(){
        clear();host.removeCallbacks(update);popup.dismiss();popup.contentView=null;box=null
        if (dock.parent===host) host.removeView(dock)
        (body.parent as? ViewGroup)?.takeIf { it!==host }?.removeView(body)
        if(body.parent==null)host.addView(body,LinearLayout.LayoutParams(-1,height))
    }
}
