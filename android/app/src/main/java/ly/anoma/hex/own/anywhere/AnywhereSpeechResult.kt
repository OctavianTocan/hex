package ly.anoma.hex.own

import android.app.KeyguardManager
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.widget.Toast
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.hexClip

/** An in-memory result owned by the explicit dock, not a text editor. Copy is always a separate user action. */
internal class AnywhereSpeechResult(private val context:Context,private val main:Handler,private val close:()->Unit,private val useAnywhereAnchor:Boolean=true,private val allowed:()->Boolean={AnywhereLink.enabled},private val copiedWords:((Long)->Unit)?=null){
    private var original="";private var raw="";private var processed:String?=null;private var choice=0
    private var pending=false;private var painted:Triple<String,String,Boolean>?=null
    private val expire=Runnable{close()}
    private var window:AnywhereSpeechWindow?=null
    val active get()=original.isNotBlank()
    private fun locked()=context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked==true
    fun offer(original:String,raw:String,processing:Boolean=false,showNow:Boolean=true):Boolean{
        if(original.isBlank()||active)return false
        this.original=original;this.raw=raw;pending=processing
        main.postDelayed(expire,120_000L);return !showNow||display()
    }
    fun processed(value:String?,reason:Int?=null){pending=false;processed=value?.takeIf{it.isNotBlank()};choice=0;if(reason!=null)Toast.makeText(context,reason,Toast.LENGTH_LONG).show();display()}
    private fun selections()=buildList{add(R.string.post_original to original);processed?.let{add(R.string.post_result to it)};if(raw.isNotBlank()&&raw!=original)add(R.string.post_recognized to raw)}
    fun display():Boolean{
        if(!active)return false
        if(locked()||AnywhereLink.focused?.anywhereProtected()==true){hide();return true}
        if(!allowed()||!android.provider.Settings.canDrawOverlays(context)){hide();return false}
        val control=window?:AnywhereSpeechWindow(context,::copy,close,::next,useAnywhereAnchor).also{window=it}
        val entries=selections();val (title,text)=entries[choice.coerceIn(entries.indices)]
        val status=when{pending->context.getString(R.string.post_review);else->context.getString(title)}
        val state=Triple(text,status,entries.size>1)
        if(state!=painted||!control.showing){control.view.result(text,status,entries.size>1);painted=state}
        return control.showing||control.open()
    }
    private fun next(){if(!active)return;choice=(choice+1)%selections().size;display()}
    fun copy(){
        if(!active||locked()||AnywhereLink.focused?.anywhereProtected()==true)return
        val text=selections()[choice.coerceIn(selections().indices)].second
        val copied=runCatching{context.getSystemService(ClipboardManager::class.java).setPrimaryClip(hexClip(context.getString(R.string.anywhere_dictation_result),text))}.isSuccess
        if(copied){copiedWords?.invoke(ly.anoma.hex.speech.OutcomeWords.count(text));Toast.makeText(context,R.string.quick_copied,Toast.LENGTH_SHORT).show();close()}
        else Toast.makeText(context,R.string.anywhere_launch_failed,Toast.LENGTH_LONG).show()
    }
    fun hide(){window?.close();window=null;painted=null}
    fun reload(){window?.reload();display()}
    fun retire(){main.removeCallbacks(expire);window?.close();window=null;original="";raw="";processed=null;choice=0;pending=false;painted=null}
}
