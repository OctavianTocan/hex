package ly.anoma.hex.own

import android.content.Context

/** One complete contextual group for each supported language. Whole bundled
 * groups still win exactly as before; private files are never mixed. */
internal object PhraseAssets {
    internal class Source(private val actual:LeanData.Source){
        val identity get()=actual.identity
        fun open(name:String)=actual.open("nets/$name")
        fun bytes(name:String)=actual.bytes("nets/$name")
        fun map(name:String)=actual.map("nets/$name")
    }
    fun revision(language:String)=LeanData.epoch("phrase-$language") to LeanData.epoch("shared-sentence").takeIf{language=="en"}
    fun source(context:Context,language:String)=if(language in Sentence.KNOWN)LeanData.source(context,"phrase-$language")?.let(::Source)else null
    fun selected(context:Context)=LeanTyping.selectedLanguages(context).filter{it in Sentence.KNOWN}.toSet()
    fun readyForSlim(context:Context):Boolean{
        val languages=selected(context)
        return languages.all{LeanData.retained(context,"phrase-$it")}&&languages==selected(context)
    }
    fun prepareSelectedOffline(context:Context):Boolean{
        val languages=selected(context)
        return languages.all{language->LeanData.retain(context,"phrase-$language"){language in selected(context)}}&&languages==selected(context)&&readyForSlim(context)
    }
}
