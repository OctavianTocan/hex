package ly.anoma.hex.own

/** Ephemeral normalized touch energy for living backgrounds. Only the keyboard's own touch surface can feed it;
 * no text, key identity, timings log or persistence. A fixed six-event ring expires after 1.6 seconds. */
internal class BackgroundTouch {
    private val xs=FloatArray(SLOTS);private val ys=FloatArray(SLOTS);private val whenAt=LongArray(SLOTS){-1L}
    private var next=0
    var left=0f;private set
    var top=0f;private set
    var wide=0f;private set
    var high=0f;private set
    val hasPlane get()=wide>0f&&high>0f
    fun plane(x:Float,y:Float,w:Float,h:Float){left=x;top=y;wide=w.coerceAtLeast(0f);high=h.coerceAtLeast(0f)}
    fun touch(x:Float,y:Float,at:Long):Boolean {
        if(!hasPlane||x<left||x>left+wide||y<top||y>top+high)return false
        pulse((x-left)/wide,(y-top)/high,at);return true
    }
    fun pulse(x:Float,y:Float,at:Long){xs[next]=x.coerceIn(0f,1f);ys[next]=y.coerceIn(0f,1f);whenAt[next]=at;next=(next+1)%SLOTS}
    fun x(i:Int)=xs[i];fun y(i:Int)=ys[i]
    fun age(i:Int,now:Long):Float = if(whenAt[i]<0||now<whenAt[i])1f else ((now-whenAt[i]).toFloat()/LIFE_MS).coerceIn(0f,1f)
    fun weight(i:Int,now:Long)=(1f-age(i,now)).let{it*it}
    private fun influence(i:Int,x:Float,y:Float,now:Long):Float {
        val dx=x-xs[i];val dy=y-ys[i]
        return weight(i,now)*(1f-(dx*dx+dy*dy)/.20f).coerceIn(0f,1f)
    }
    fun energy(x:Float,y:Float,now:Long):Float {var energy=0f;for(i in 0 until SLOTS)energy+=influence(i,x,y,now);return energy.coerceIn(0f,1f)}
    fun driftX(x:Float,y:Float,now:Long):Float {var v=0f;for(i in 0 until SLOTS)v+=(x-xs[i])*influence(i,x,y,now);return v.coerceIn(-.5f,.5f)}
    fun driftY(x:Float,y:Float,now:Long):Float {var v=0f;for(i in 0 until SLOTS)v+=(y-ys[i])*influence(i,x,y,now);return v.coerceIn(-.5f,.5f)}
    companion object { const val SLOTS=6; const val LIFE_MS=1_600L }
}
