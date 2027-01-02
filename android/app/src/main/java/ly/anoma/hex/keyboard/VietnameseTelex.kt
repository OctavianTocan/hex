package ly.anoma.hex.keyboard

import java.text.Normalizer

/** An independent bounded Telex composition for the explicitly selected Vietnamese
 * layout. Only the current owned composing syllable exists here; no dictionary,
 * history beyond the composing key sequence, model or network. Uses standard
 * traditional tone placement (hòa, khỏe, quý), not predictive correction. */
internal class VietnameseTelex {
    private data class Glyph(val letter:Char,val tone:Char?=null)
    private data class State(val visible:String="",val literal:String="",val last:Char?=null,
                             val before:String?=null,val passthrough:Boolean=false)
    private data class Syllable(val vowels:IntRange,val coda:String)
    private var state=State()
    private val undo=ArrayDeque<State>()
    val isEmpty get()=undo.isEmpty()
    val full get()=undo.size>=48
    val visible get()=state.visible
    fun reset(){state=State();undo.clear()}
    fun type(key:Char):String {
        check(!full&&key.lowercaseChar() in 'a'..'z')
        undo.addLast(state);state=step(state,key);return visible
    }
    fun backspace():String?{state=undo.removeLastOrNull()?:return null;return visible}

    private fun step(s:State,key:Char):State {
        val k=key.lowercaseChar();val literal=s.literal+key
        if(s.passthrough)return State(s.visible+key,literal,passthrough=true)
        // Repeating the modifier deliberately types it literally. For a tone,
        // remove the tone that is currently shown (whether or not it replaced another).
        if(s.last==k&&s.before!=null){
            val next=(if(k in tones) withoutTone(s.visible) else s.before)+key
            return State(next,next)
        }
        val g=glyphs(s.visible);val syl=syllable(g)
        if(k=='z'&&g.any{it.tone!=null||it.letter.lowercaseChar() in "ăâêôơưđ"}){
            val plain=g.joinToString(""){x->
                val c=when(x.letter.lowercaseChar()){'ă','â'->'a';'ê'->'e';'ô','ơ'->'o';'ư'->'u';'đ'->'d';else->x.letter.lowercaseChar()}
                (if(x.letter.isUpperCase())c.uppercaseChar()else c).toString()
            }
            return State(plain,plain)
        }
        if(k=='d'&&g.size==1&&g[0].letter.lowercaseChar()=='d'){
            val next=if(g[0].letter.isUpperCase())"Đ" else "đ"
            return State(next,literal,k,s.visible)
        }
        val requested=tones[k]
        if(requested!=null&&syl!=null){
            val changed=withTone(g,syl,requested)
            return State(render(changed),literal,k,s.visible)
        }
        if(syl!=null&&(k=='a'||k=='e'||k=='o'||k=='w')){
            val matching=syl.vowels.lastOrNull{idx->if(k=='w')g[idx].letter.lowercaseChar() in "aou" else g[idx].letter.lowercaseChar()==k}
            if(matching!=null){
                val shaped=g.toMutableList()
                fun set(i:Int,letter:Char){shaped[i]=shaped[i].copy(letter=if(shaped[i].letter.isUpperCase())letter.uppercaseChar() else letter)}
                val from=g[matching].letter.lowercaseChar()
                if(k=='w'&&from=='o'&&matching>syl.vowels.first&&g[matching-1].letter.lowercaseChar()=='u')set(matching-1,'ư')
                val to=if(k=='w')when(from){'a'->'ă';'o'->'ơ';else->'ư'}else when(k){'a'->'â';'e'->'ê';else->'ô'}
                set(matching,to)
                syllable(shaped)?.let{next->
                    val existing=g.firstNotNullOfOrNull{it.tone}
                    val output=if(existing==null)shaped else withTone(shaped,next,existing)
                    return State(render(output),literal,k,s.visible)
                }
            }
        }
        val added=g+Glyph(key)
        val next=syllable(added)
        val existing=g.firstNotNullOfOrNull{it.tone}
        // If a positively composed syllable subsequently becomes a foreign
        // sequence, restore only this composing token's actual typed letters.
        if(s.visible!=s.literal&&next==null&&g.any{isVowel(it.letter)})return State(literal,literal,passthrough=true)
        return State(render(if(next!=null&&existing!=null)withTone(added,next,existing)else added),literal)
    }

    private fun syllable(g:List<Glyph>):Syllable? {
        val lower=g.map{it.letter.lowercaseChar()}
        var first=lower.indexOfFirst(::isVowel);if(first<0)return null
        if(first+1<lower.size&&isVowel(lower[first+1])&&first>0&&
            (lower[first-1]=='q'&&lower[first]=='u'||lower[first-1]=='g'&&lower[first]=='i'))first++
        var last=first;while(last+1<lower.size&&isVowel(lower[last+1]))last++
        if(lower.drop(last+1).any(::isVowel))return null
        val onset=lower.take(first).joinToString("");val nucleus=lower.subList(first,last+1).joinToString("");val coda=lower.drop(last+1).joinToString("")
        if(onset !in onsets||nucleus !in nuclei||coda !in codas)return null
        return Syllable(first..last,coda)
    }
    private fun withTone(g:List<Glyph>,s:Syllable,tone:Char):List<Glyph>{
        val vowels=s.vowels
        val shaped=vowels.lastOrNull{g[it].letter.lowercaseChar() in "ăâêôơư"}
        val at=shaped?:when { vowels.first==vowels.last -> vowels.first; vowels.last-vowels.first>=2 -> vowels.first+1; s.coda.isNotEmpty()->vowels.last; else->vowels.first }
        return g.mapIndexed{i,x->x.copy(tone=if(i==at)tone else null)}
    }
    private fun glyphs(text:String)=text.map{c->
        val de=Normalizer.normalize(c.toString(),Normalizer.Form.NFD)
        val tone=de.firstOrNull{it in tones.values}
        val shaped=Normalizer.normalize(de.filter{it !in tones.values},Normalizer.Form.NFC).singleOrNull()?:c
        Glyph(shaped,tone)
    }
    private fun withoutTone(text:String)=render(glyphs(text).map{it.copy(tone=null)})
    private fun render(g:List<Glyph>)=g.joinToString(""){x->if(x.tone==null)x.letter.toString()else Normalizer.normalize("${x.letter}${x.tone}",Normalizer.Form.NFC)}

    companion object {
        private val tones=mapOf('s' to '\u0301','f' to '\u0300','r' to '\u0309','x' to '\u0303','j' to '\u0323')
        private fun isVowel(c:Char)=c.lowercaseChar() in "aăâeêioôơuưy"
        private val onsets=setOf("","b","c","ch","d","đ","g","gh","gi","h","k","kh","l","m","n","ng","ngh","nh","p","ph","qu","r","s","t","th","tr","v","x")
        private val codas=setOf("","c","ch","m","n","ng","nh","p","t")
        // Core Vietnamese nuclei and partial unmarked spellings needed while a
        // Telex operator is still being typed (e.g. huye -> huyê, ưo -> ươ).
        private val nuclei=setOf("a","ă","â","e","ê","i","o","ô","ơ","u","ư","y","ai","ao","au","ay","âu","ây","eo","êu","ia","ie","iê","iu","oa","oă","oe","oi","oo","ôi","ơi","ua","uâ","uê","ui","uo","uô","uy","ưa","ưi","ưo","ươ","ưu","ye","yê","ieu","iêu","oai","oao","oay","oeo","uai","uao","uay","uây","uoi","uôi","uơi","ươi","ươu","uyu","uye","uyê","yeu","yêu")
        fun holdRows(letter:Char):List<List<String>> {
            val shapes=when(letter.lowercaseChar()){'a'->"aăâ";'e'->"eê";'o'->"oôơ";'u'->"uư";'i'->"i";'y'->"y";'d'->return listOf(listOf(letter.toString(),if(letter.isUpperCase())"Đ" else "đ"));else->return emptyList()}
            return shapes.map{shape->val c=if(letter.isUpperCase())shape.uppercaseChar()else shape;listOf(c.toString())+tones.values.map{Normalizer.normalize("$c$it",Normalizer.Form.NFC)}}
        }
    }
}
