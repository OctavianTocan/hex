package ly.anoma.hex.own

/** Ephemeral normalized touch energy for living backgrounds. Only the keyboard's own touch surface can feed it;
 * no text, key identity, timings log or persistence. A fixed six-event ring expires after 1.6 seconds. */
internal class BackgroundTouch {
    private val xs=FloatArray(SLOTS);private val ys=FloatArray(SLOTS);private val whenAt=LongArray(SLOTS){-1L}
    private var next=0
    private val weights = FloatArray(SLOTS)
    private var weightsAt = Long.MIN_VALUE
    private var weighted = false
    private var sampled = false
    private var sampleX = 0f; private var sampleY = 0f
    private var sampleEnergy = 0f; private var sampleDx = 0f; private var sampleDy = 0f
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
    fun pulse(x:Float,y:Float,at:Long){xs[next]=x.coerceIn(0f,1f);ys[next]=y.coerceIn(0f,1f);whenAt[next]=at;next=(next+1)%SLOTS;weighted=false;sampled=false}
    fun x(i:Int)=xs[i];fun y(i:Int)=ys[i]
    fun age(i:Int,now:Long):Float = if(whenAt[i]<0||now<whenAt[i])1f else ((now-whenAt[i]).toFloat()/LIFE_MS).coerceIn(0f,1f)
    fun weight(i:Int,now:Long)=(1f-age(i,now)).let{it*it}
    /** A particle often asks for x drift, y drift and energy consecutively. Compute the same six influences once,
     * and retain only the last point and the time's six weights (no per-particle allocation/history). */
    private fun sample(x: Float, y: Float, now: Long) {
        if (!weighted || weightsAt != now) {
            for (i in 0 until SLOTS) weights[i] = weight(i,now)
            weightsAt = now; weighted = true; sampled = false
        }
        if (sampled && sampleX == x && sampleY == y) return
        var energy = 0f; var driftX = 0f; var driftY = 0f
        for (i in 0 until SLOTS) {
            if (weights[i] == 0f) continue
            val dx = x - xs[i]; val dy = y - ys[i]
            val influence = weights[i] * (1f - (dx*dx + dy*dy) / .20f).coerceIn(0f,1f)
            energy += influence; driftX += dx * influence; driftY += dy * influence
        }
        sampleX = x; sampleY = y; sampled = true
        sampleEnergy = energy.coerceIn(0f,1f); sampleDx = driftX.coerceIn(-.5f,.5f); sampleDy = driftY.coerceIn(-.5f,.5f)
    }
    fun energy(x: Float,y: Float,now: Long): Float { sample(x,y,now); return sampleEnergy }
    fun driftX(x: Float,y: Float,now: Long): Float { sample(x,y,now); return sampleDx }
    fun driftY(x: Float,y: Float,now: Long): Float { sample(x,y,now); return sampleDy }
    companion object { const val SLOTS=6; const val LIFE_MS=1_600L }
}
