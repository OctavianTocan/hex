package ly.anoma.hex.verify

import android.graphics.Canvas
import ly.anoma.hex.own.BackgroundPainter
import ly.anoma.hex.own.BackgroundScene
import ly.anoma.hex.own.SceneContrast
import ly.anoma.hex.own.BackgroundTouch
import ly.anoma.hex.own.BackgroundFrameClock
import ly.anoma.hex.own.SceneRecordingCache
import ly.anoma.hex.own.backgroundMoves
import java.io.File

/** Actual production geometry, contrast and motion gate. The optional host Java2D Canvas captures draw calls and rasterizes
 * the exact painter, not Android touch/layout/visual performance. Run with the isolated scene-stubs ahead of the Android jar. */
internal object Scenes {
    @JvmStatic fun main(args: Array<String>) {
        // A bounded exhaustive transition check on the actual, non-persisted six-event ring. Every point remains
        // normalized; off-plane touches do not mutate it; overwrite and expiration match a separate sequence model.
        var ringCases=0
        data class Pulse(val x:Float,val y:Float,val at:Long)
        for (trace in 0 until 4096) {
            val ring=BackgroundTouch();ring.plane(10f,20f,100f,80f)
            val slots=Array<Pulse?>(BackgroundTouch.SLOTS){null};var next=0;var now=1000L
            for(step in 0 until 12){
                when((trace ushr ((step%6)*2)) and 3){
                    0->{ check(!ring.touch(9f,40f,now)) }
                    1->{check(ring.touch(35f,40f,now));slots[next]=Pulse(.25f,.25f,now);next=(next+1)%slots.size}
                    2->{check(ring.touch(110f,100f,now));slots[next]=Pulse(1f,1f,now);next=(next+1)%slots.size}
                    3->{now+=800;check(!ring.touch(111f,100f,now))}
                }
                for(i in slots.indices){val pulse=slots[i]
                    if(pulse!=null){check(ring.x(i)==pulse.x&&ring.y(i)==pulse.y)}
                    val expected=if(pulse==null)1f else ((now-pulse.at).toFloat()/1600f).coerceIn(0f,1f)
                    check(ring.age(i,now)==expected);check(ring.age(i,0L)==1f);check(ring.weight(i,now)==(1f-expected)*(1f-expected))
                    check(ring.age(i,now+1600)==1f)
                }
                for(x in listOf(0f,.25f,.5f,1f))for(y in listOf(0f,.25f,.5f,1f)){
                    var energy=0f;var dx=0f;var dy=0f
                    for(pulse in slots){
                        val age=if(pulse==null)1f else ((now-pulse.at).toFloat()/1600f).coerceIn(0f,1f)
                        val fx=x-(pulse?.x?:0f);val fy=y-(pulse?.y?:0f)
                        val influence=(1f-age)*(1f-age)*(1f-(fx*fx+fy*fy)/.20f).coerceIn(0f,1f)
                        energy+=influence;dx+=fx*influence;dy+=fy*influence
                    }
                    check(ring.energy(x,y,now)==energy.coerceIn(0f,1f))
                    check(ring.driftX(x,y,now)==dx.coerceIn(-.5f,.5f))
                    check(ring.driftY(x,y,now)==dy.coerceIn(-.5f,.5f))
                    check(ring.energy(x,y,now+1600)==0f)
                }
                ringCases++;now+=100
            }
        }
        println("$ringCases bounded actual touch-ring transitions (normalization, off-plane rejection, overwrite, expiration and bounded energy); zero broken")
        // A separate transition oracle: advance, key-only redraw/pulse, stop, resize, plane-change and invalidate.
        // Every sampled revision/geometry is safe to reuse; a touch never advances the background or commits a key.
        var cacheCases=0
        for(trace in 0 until 65536){
            val clock=BackgroundFrameClock();val cache=SceneRecordingCache()
            var moving=false;var revision=0L;var time=0L;var touch=-1L;var valid=false
            var cachedRevision=-1L;var cw=0f;var ch=0f;var cp=false
            var width=100f;var height=90f;var plane=true;var now=1000L
            for(step in 0 until 8){
                when((trace ushr ((step%8)*2)) and 3){
                    0->{clock.advance(now);moving=true;time=now;revision++}
                    1->{clock.touched(now);touch=now}
                    2->{check(clock.stop()==moving);if(moving){moving=false;time=0;revision++};touch=-1}
                    3->{if(step%2==0)width+=20 else height+=10;plane=!plane;cache.invalidate();valid=false}
                }
                check(clock.moving==moving&&clock.sampledAt==time&&clock.revision==revision)
                check(clock.delay(now)==if(touch>=0&&now-touch<=220)68L else 34L)
                check(kotlin.math.abs(clock.time(100)-(if(moving)time/1000f else 4f))<.0001f)
                val reuse=valid&&cachedRevision==revision&&cw==width&&ch==height&&cp==plane
                check(cache.matches(clock.revision,width,height,plane)==reuse)
                if(!reuse){cache.record(clock.revision,width,height,plane);valid=true;cachedRevision=revision;cw=width;ch=height;cp=plane}
                check(cache.matches(clock.revision,width,height,plane))
                check(!cache.matches(clock.revision,width+1,height,plane))
                check(!cache.matches(clock.revision,width,height,!plane))
                check(!cache.matches(clock.revision+1,width,height,plane))
                now+=if(step%3==0)300 else 32;cacheCases++
            }
        }
        println("$cacheCases actual clock/cache transition and geometry checks; same frame reused, changed sample/size/plane rejected, no advance from touches, correct still and active cadence; zero broken")
        val out=File(args[0]).apply { mkdirs() }
        val scenes=BackgroundScene.entries
        var gates=0
        for(scene in scenes) for(paused in listOf(false,true)) for(visible in listOf(false,true)) for(anim in listOf(false,true)) for(saving in listOf(false,true)) {
            check(backgroundMoves(scene,paused,visible,anim,saving)==(scene!=BackgroundScene.Off&&!paused&&visible&&anim&&!saving));gates++
            check(BackgroundScene.stored(scene.name)==scene)
        }
        check(BackgroundScene.stored("future scene") == BackgroundScene.Off)
        var caps=0
        for(scene in scenes)for(strength in listOf(0,75,100))for(through in listOf(false,true))for(photo in listOf(false,true)) {
            val alpha=SceneContrast.capFor(scene,strength,through,photo,0xffeeeeee.toInt(),0xff111111.toInt(),0xff222222.toInt())
            if(scene==BackgroundScene.Off||strength==0)check(alpha==if(photo)208 else 255)
            else if(!through)check(alpha==255)else check(alpha in 112..255)
            caps++
        }
        val channels=listOf(0,32,64,128,192,255); var contrasts=0
        for(r in channels)for(g in channels)for(b in channels) {
            val fill=0xff000000.toInt() or (r shl 16) or (g shl 8) or b
            for(ink in listOf(0xff000000.toInt(),0xffffffff.toInt(),0xff999999.toInt())) for(quiet in listOf(ink,0xff777777.toInt())) {
                val cap=SceneContrast.cap(fill,ink,quiet)
                check(cap in 112..255)
                for(back in listOf(0xff000000.toInt(),0xffffffff.toInt(),0xffee4400.toInt(),0xff22bb77.toInt(),0xff3366ee.toInt(),0xff777777.toInt())) { val shown=SceneContrast.composite(fill,back,cap)
                    check(SceneContrast.contrast(ink,shown)+.00002>=minOf(4.5,SceneContrast.contrast(ink,fill)))
                    check(SceneContrast.contrast(quiet,shown)+.00002>=minOf(4.5,SceneContrast.contrast(quiet,fill)))
                    contrasts++
                }
                for(scene in scenes.drop(1)) for(strength in listOf(0,54,88,100)) {
                    val tinted=SceneContrast.tint(fill,ink,scene.first,strength)
                    check(SceneContrast.contrast(ink,tinted)+.00002>=minOf(4.5,SceneContrast.contrast(ink,fill)))
                    if(strength==0)check(tinted==fill)
                    contrasts++
                }
                for(scene in scenes.drop(1)) {
                    val palette=SceneContrast.palette(fill,ink,intArrayOf(scene.first,scene.second,0xff758bd9.toInt()),88)
                    for(a in palette)for(b in palette)for(alpha in listOf(32,128,224)) {
                        val overlap=SceneContrast.composite(a,b,alpha)
                        check(SceneContrast.contrast(ink,overlap)+.00002>=minOf(4.5,SceneContrast.contrast(ink,fill)))
                        contrasts++
                    }
                }
            }
        }
        // The default light/dark foregrounds no longer pin transparent keys at the previous 224/255 alpha.
        check(SceneContrast.cap(0xffeeeeee.toInt(),0xff111111.toInt(),0xff333333.toInt())<224)
        check(SceneContrast.cap(0xff282c34.toInt(),0xfff8f6fa.toInt(),0xffeeeeee.toInt())<224)
        val middle=0xff757575.toInt()
        val recovered=SceneContrast.palette(middle,0xff000000.toInt(),intArrayOf(0xff251a15.toInt(),0xff21172a.toInt()),88)
        check(recovered.any{it!=middle})
        val ctor=Canvas::class.java.getConstructor(Int::class.javaPrimitiveType,Int::class.javaPrimitiveType,Int::class.javaPrimitiveType)
        val calls=Canvas::class.java.getMethod("drawCalls");val fingerprint=Canvas::class.java.getMethod("fingerprint");val png=Canvas::class.java.getMethod("png",String::class.java)
        val difference=Canvas::class.java.getMethod("pixelDifference",Canvas::class.java)
        val keyRect=Canvas::class.java.getMethod("keyCaps",Int::class.javaPrimitiveType,Int::class.javaPrimitiveType)
        var frames=0;var maxCalls=0;val distinct=HashSet<Long>();var interactions=0;var smallestDelta=Int.MAX_VALUE;var smallestVisible=Int.MAX_VALUE
        val start=System.nanoTime()
        for(scene in scenes) for((name,dims) in listOf("phone" to (420 to 232), "fold" to (700 to 220), "compact" to (420 to 64))) {
            val (w,h)=dims
            for(light in listOf(false,true)) {
                val base=if(light)0xffece9f0.toInt() else 0xff171b25.toInt();val ink=if(light)0xff202129.toInt() else 0xfff5f4f8.toInt()
                val painter=BackgroundPainter(scene,base,ink,0xff758bd9.toInt(),75,false,vivid=true)
                val hashes=mutableListOf<Long>()
                for(t in listOf(4f,5.25f,88.25f)) {
                    val canvas=ctor.newInstance(w,h,base);painter.draw(canvas,0f,0f,w.toFloat(),h.toFloat(),t)
                    val count=calls.invoke(canvas) as Int;maxCalls=maxOf(count,maxCalls);check(count<=150)
                    check((count==0)==(scene==BackgroundScene.Off))
                    hashes+=fingerprint.invoke(canvas) as Long;frames++
                    if(name=="phone"&&t==4f) { png.invoke(canvas,File(out,"${scene.name}-${if(light)"light" else "dark"}.png").absolutePath);if(!light)check(distinct.add(hashes.last())) { "duplicate scene ${scene.name}" } }
                }
                check((hashes.toSet().size>1)==(scene!=BackgroundScene.Off)) { "$scene does not change $dims $light" }
                val motion=BackgroundTouch();motion.plane(0f,0f,w.toFloat(),h.toFloat())
                check(!motion.touch(-1f,h/2f,1000));check(motion.touch(w*.45f,h*.43f,1000));check(motion.touch(w*.60f,h*.64f,1090))
                val plain=ctor.newInstance(w,h,base);painter.draw(plain,0f,0f,w.toFloat(),h.toFloat(),5.25f)
                val touched=ctor.newInstance(w,h,base);painter.draw(touched,0f,0f,w.toFloat(),h.toFloat(),5.25f,motion,1200)
                val expired=ctor.newInstance(w,h,base);painter.draw(expired,0f,0f,w.toFloat(),h.toFloat(),5.25f,motion,2800)
                check(fingerprint.invoke(expired)==fingerprint.invoke(plain))
                val delta=difference.invoke(plain,touched) as Int
                check((delta>0)==(scene!=BackgroundScene.Off)) { "touch did not alter $scene" }
                if(scene!=BackgroundScene.Off)smallestDelta=minOf(smallestDelta,delta)
                val capFill=if(light)0xfffaf9fb.toInt()else 0xff25303e.toInt();val cap=SceneContrast.cap(capFill,ink,ink)
                keyRect.invoke(plain,capFill,cap);keyRect.invoke(touched,capFill,cap)
                val through=difference.invoke(plain,touched) as Int
                check((through>0)==(scene!=BackgroundScene.Off)) { "touch became invisible through keys: $scene" }
                if(scene!=BackgroundScene.Off)smallestVisible=minOf(smallestVisible,through)
                if(name=="phone"&&scene==BackgroundScene.Koi&&light){png.invoke(plain,File(out,"Koi-keycaps-idle.png").absolutePath);png.invoke(touched,File(out,"Koi-keycaps-touch.png").absolutePath)}
                interactions++
            }
        }
        println("$gates motion gate cases, $caps ground/scene-cap choices, $contrasts contrast cases, $frames geometry/raster frames, ${distinct.size} unique dark scenes, $interactions pulse/expiry/composited-key cases (minimum $smallestDelta changed pixels, $smallestVisible through caps), max $maxCalls idle draw calls/frame, host raster ${(System.nanoTime()-start)/1_000_000} ms total; 0 broken")
    }
}
