package ly.anoma.hex.own

import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLSurface
import android.opengl.EGLExt
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.SystemClock
import android.view.Surface
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** A single approved VirtualDisplay feeds this texture, never a second projection.
 * Draw actual screen buffers into the hardware encoder and the existing still
 * reader. All EGL, SurfaceTexture and codec work is confined to the still worker. */
internal class AnnotateVideoCapture(private val folder:File,sourceWidth:Int,sourceHeight:Int) {
    private val dimensions=VideoDimensions.fit(sourceWidth,sourceHeight)
    private val codec=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    private var codecSurface:Surface?=null
    private val display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private var context=EGL14.EGL_NO_CONTEXT
    private var outside=EGL14.EGL_NO_SURFACE
    private var recording=EGL14.EGL_NO_SURFACE
    private var pictures=EGL14.EGL_NO_SURFACE
    private var config:EGLConfig?=null
    private var source:SurfaceTexture?=null
    private var sourceSurface:Surface?=null
    private var name=0
    private var program=0
    private var sourceWidth=0
    private var sourceHeight=0
    private val matrix=FloatArray(16)
    private val vertices=ByteBuffer.allocateDirect(16*4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(floatArrayOf(-1f,-1f,0f,0f,1f,-1f,1f,0f,-1f,1f,0f,1f,1f,1f,1f,1f));position(0)
    }
    private var format:MediaFormat?=null
    private var muxer:MediaMuxer?=null
    private var track=-1
    private var part:File?=null
    private var segmentFirst=-1L
    private var lastWritten=-1L
    private var lastFrame=-1L
    private var lastStill=-1L
    private var validTexture=false
    private var stillPending=false
    private var closed=false
    private val info=MediaCodec.BufferInfo()

    init {
        try {
            check(folder.isDirectory||folder.mkdirs())
            val wanted=MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC,dimensions.width,dimensions.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE,3_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE,30)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,2)
                setInteger(MediaFormat.KEY_MAX_B_FRAMES,0)
            }
            codec.configure(wanted,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE)
            codecSurface=codec.createInputSurface();codec.start()
            check(display!=EGL14.EGL_NO_DISPLAY)
            check(EGL14.eglInitialize(display,IntArray(2),0,IntArray(2),0))
            val configs=arrayOfNulls<EGLConfig>(1);val count=IntArray(1)
            check(EGL14.eglChooseConfig(display,intArrayOf(EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,
                EGL14.EGL_ALPHA_SIZE,8,EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,EGL14.EGL_SURFACE_TYPE,
                EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,0x3142,1,EGL14.EGL_NONE),0,configs,0,1,count,0)&&count[0]>0)
            config=checkNotNull(configs[0])
            context=EGL14.eglCreateContext(display,config,EGL14.EGL_NO_CONTEXT,intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE),0)
            check(context!=EGL14.EGL_NO_CONTEXT)
            outside=EGL14.eglCreatePbufferSurface(display,config,intArrayOf(EGL14.EGL_WIDTH,1,EGL14.EGL_HEIGHT,1,EGL14.EGL_NONE),0)
            current(outside)
            recording=window(checkNotNull(codecSurface));program=program()
        }catch(fault:Throwable){dispose();throw fault}
    }

    private fun current(surface:EGLSurface){check(surface!=EGL14.EGL_NO_SURFACE&&EGL14.eglMakeCurrent(display,surface,surface,context))}
    private fun window(surface:Surface):EGLSurface=EGL14.eglCreateWindowSurface(display,config,surface,intArrayOf(EGL14.EGL_NONE),0).also{check(it!=EGL14.EGL_NO_SURFACE)}
    private fun shader(kind:Int,code:String):Int {
        val result=GLES20.glCreateShader(kind);GLES20.glShaderSource(result,code);GLES20.glCompileShader(result)
        val status=IntArray(1);GLES20.glGetShaderiv(result,GLES20.GL_COMPILE_STATUS,status,0)
        if(status[0]==0){val reason=GLES20.glGetShaderInfoLog(result);GLES20.glDeleteShader(result);error(reason)}
        return result
    }
    private fun program():Int {
        val vertex=shader(GLES20.GL_VERTEX_SHADER,"attribute vec2 p; attribute vec2 uv; uniform mat4 m; varying vec2 v; void main(){gl_Position=vec4(p,0.,1.);v=(m*vec4(uv,0.,1.)).xy;}")
        val fragment=shader(GLES20.GL_FRAGMENT_SHADER,"#extension GL_OES_EGL_image_external : require\nprecision mediump float; varying vec2 v; uniform samplerExternalOES image; void main(){gl_FragColor=texture2D(image,v);}")
        val result=GLES20.glCreateProgram();GLES20.glAttachShader(result,vertex);GLES20.glAttachShader(result,fragment);GLES20.glLinkProgram(result)
        GLES20.glDeleteShader(vertex);GLES20.glDeleteShader(fragment)
        val status=IntArray(1);GLES20.glGetProgramiv(result,GLES20.GL_LINK_STATUS,status,0);check(status[0]!=0)
        return result
    }

    /** Called only after the VirtualDisplay is detached from its former surface. */
    fun attach(width:Int,height:Int,still:Surface,on:Handler,arrived:(SurfaceTexture)->Unit):Surface {
        detach();current(outside);sourceWidth=width;sourceHeight=height
        val textures=IntArray(1);GLES20.glGenTextures(1,textures,0);name=textures[0];check(name!=0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,name)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE)
        val input=SurfaceTexture(name);source=input;input.setDefaultBufferSize(width,height)
        input.setOnFrameAvailableListener({actual->if(actual===source)arrived(actual)},on)
        pictures=window(still)
        return Surface(input).also{sourceSurface=it}
    }
    fun detach(){
        validTexture=false;stillPending=false;lastStill=-1L
        if(context!=EGL14.EGL_NO_CONTEXT)current(outside)
        source?.setOnFrameAvailableListener(null);sourceSurface?.release();sourceSurface=null;source?.release();source=null
        if(name!=0){GLES20.glDeleteTextures(1,intArrayOf(name),0);name=0}
        if(pictures!=EGL14.EGL_NO_SURFACE){EGL14.eglDestroySurface(display,pictures);pictures=EGL14.EGL_NO_SURFACE}
    }
    /** New display buffers can arrive at any rate; coalesce to <=30fps with
     * bounded still cadence. While visually static, repeat only the last real
     * current display buffer, so its timeline does not collapse. */
    /** The still consumer and producer share this handler. Never enqueue a
     * second still before the first is acquired so their buffer queue cannot
     * make the video worker wait on itself. */
    fun stillConsumed(){stillPending=false}
    fun frame(new:SurfaceTexture?,timeUs:Long,stillWanted:Boolean,allowed:()->Boolean){
        if(!allowed()||source==null)return
        current(outside)
        if(new!=null){if(new!==source)return;new.updateTexImage();new.getTransformMatrix(matrix);validTexture=true}
        if(!validTexture||!allowed())return
        drain(false)
        if(timeUs-lastFrame>=33_333L||lastFrame<0){
            val at=maxOf(timeUs,lastFrame+1)
            draw(recording,dimensions.width,dimensions.height,true)
            if(!allowed()){current(outside);return}
            check(EGLExt.eglPresentationTimeANDROID(display,recording,at*1000L))
            check(EGL14.eglSwapBuffers(display,recording));lastFrame=at
            drain(false)
        }
        if(!stillPending&&allowed()&&(lastStill<0||timeUs-lastStill>=80_000L||stillWanted&&timeUs-lastStill>=33_333L)){
            draw(pictures,sourceWidth,sourceHeight,false)
            if(allowed()){check(EGL14.eglSwapBuffers(display,pictures));lastStill=timeUs;stillPending=true}
        }
        current(outside)
    }
    private fun draw(to:EGLSurface,width:Int,height:Int,letterbox:Boolean){
        current(to);GLES20.glViewport(0,0,width,height);GLES20.glClearColor(0f,0f,0f,1f);GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        if(letterbox){val view=VideoDimensions.letterbox(sourceWidth,sourceHeight,width,height);GLES20.glViewport(view.x,view.y,view.width,view.height)}
        GLES20.glUseProgram(program);GLES20.glActiveTexture(GLES20.GL_TEXTURE0);GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,name)
        val p=GLES20.glGetAttribLocation(program,"p");val uv=GLES20.glGetAttribLocation(program,"uv")
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program,"m"),1,false,matrix,0);GLES20.glUniform1i(GLES20.glGetUniformLocation(program,"image"),0)
        vertices.position(0);GLES20.glEnableVertexAttribArray(p);GLES20.glVertexAttribPointer(p,2,GLES20.GL_FLOAT,false,16,vertices)
        vertices.position(2);GLES20.glEnableVertexAttribArray(uv);GLES20.glVertexAttribPointer(uv,2,GLES20.GL_FLOAT,false,16,vertices)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);GLES20.glDisableVertexAttribArray(p);GLES20.glDisableVertexAttribArray(uv)
        check(GLES20.glGetError()==GLES20.GL_NO_ERROR)
    }

    private fun openSegment(at:Long){
        check(muxer==null);val file=File(folder,"segment-$at.part");check(!file.exists())
        val out=MediaMuxer(file.path,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);part=file;muxer=out
        track=out.addTrack(checkNotNull(format));out.start();segmentFirst=at
    }
    private fun finishSegment(end:Long){
        val out=muxer?:return;val file=checkNotNull(part);muxer=null;part=null
        val first=segmentFirst;segmentFirst=-1L
        try {
            val duration=(end-first).coerceAtLeast(lastWritten-first+1)
            out.writeSampleData(track,ByteBuffer.allocate(0),MediaCodec.BufferInfo().apply{set(0,0,duration,MediaCodec.BUFFER_FLAG_END_OF_STREAM)})
            out.stop()
        }catch(fault:Throwable){file.delete();throw fault}finally{out.release()}
        val target=File(folder,"segment-$first-${end.coerceAtLeast(lastWritten+1)}.mp4")
        check(!target.exists());RandomAccessFile(file,"rw").use{it.fd.sync()}
        Files.move(file.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE)
    }
    private fun drain(ending:Boolean){
        val deadline=SystemClock.elapsedRealtime()+5_000
        while(true){
            val n=codec.dequeueOutputBuffer(info,if(ending)10_000 else 0)
            if(n==MediaCodec.INFO_TRY_AGAIN_LATER){if(!ending)return;check(SystemClock.elapsedRealtime()<deadline){"Video encoder did not finish"};continue}
            if(n==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){check(format==null);format=codec.outputFormat;continue}
            if(n<0)continue
            try{
                val eos=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
                if(info.size>0&&info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0){
                    val at=info.presentationTimeUs;val key=info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME!=0
                    check(at>=0&&at>lastWritten){"Non-monotonic video encoder timestamps"}
                    if(key&&muxer!=null&&at-segmentFirst>=30_000_000L)finishSegment(at)
                    if(muxer==null){check(key){"Video segment has no sync frame"};openSegment(at)}
                    val bytes=checkNotNull(codec.getOutputBuffer(n));bytes.position(info.offset);bytes.limit(info.offset+info.size)
                    val sample=MediaCodec.BufferInfo().apply{set(info.offset,info.size,at-segmentFirst,info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv())}
                    muxer?.writeSampleData(track,bytes,sample);lastWritten=at
                }
                if(eos)return
            }finally{codec.releaseOutputBuffer(n,false)}
        }
    }
    fun close(save:Boolean,timeUs:Long){
        if(closed)return;closed=true
        try{
            detach()
            if(save&&lastFrame>=0){codec.signalEndOfInputStream();drain(true);if(muxer!=null)finishSegment(maxOf(timeUs,lastWritten+1))}
        }finally{dispose()}
    }
    private fun dispose(){
        runCatching{detach()};runCatching{muxer?.release()};muxer=null
        if(context!=EGL14.EGL_NO_CONTEXT){runCatching{current(outside);if(program!=0)GLES20.glDeleteProgram(program)}}
        if(display!=EGL14.EGL_NO_DISPLAY){
            EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT)
            if(recording!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,recording)
            if(outside!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,outside)
            if(context!=EGL14.EGL_NO_CONTEXT)EGL14.eglDestroyContext(display,context)
            EGL14.eglTerminate(display);EGL14.eglReleaseThread()
        }
        runCatching{codec.stop()};runCatching{codec.release()};codecSurface?.release();codecSurface=null
        // A torn part was never advertised; only complete, atomic MP4 parts
        // may be used for recovery. Keep completed parts until final export.
        part?.delete();part=null
    }
}

/** Fixed even decoder dimensions; rotation letterboxes, never creates a new
 * projection or starts another video track. */
internal object VideoDimensions {
    data class Size(val width:Int,val height:Int)
    data class View(val x:Int,val y:Int,val width:Int,val height:Int)
    fun fit(width:Int,height:Int):Size{
        require(width>0&&height>0)
        val factor=minOf(1.0,1280.0/maxOf(width,height))
        fun aligned(value:Int)=((value*factor).toInt()/16*16).coerceAtLeast(16)
        return Size(aligned(width),aligned(height))
    }
    fun letterbox(width:Int,height:Int,targetWidth:Int,targetHeight:Int):View{
        require(minOf(width,height,targetWidth,targetHeight)>0)
        val factor=minOf(targetWidth.toDouble()/width,targetHeight.toDouble()/height)
        val w=(width*factor).toInt().coerceIn(1,targetWidth);val h=(height*factor).toInt().coerceIn(1,targetHeight)
        return View((targetWidth-w)/2,(targetHeight-h)/2,w,h)
    }
}
