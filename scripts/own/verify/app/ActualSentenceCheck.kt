package ly.anoma.hex.verify

import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.HexFormat
import ly.anoma.hex.own.Sentence
import ly.anoma.hex.own.SentenceNet
import ly.anoma.hex.typing.TypingModel

/** Compare actual compiled Sentence.quick and completions callers from two
 * ordinary app jars. Existing shipped model/weights only. Reflection invokes
 * the real private quick and seeds its existing heard state with synthetic
 * actual scores, without executing async/network/provider or editor paths. */
internal object ActualSentenceCheck {
    @JvmStatic fun main(args:Array<String>){
        val assets=File(args[0]);val model=TypingModel.file(File(assets,"typing/en.hextm"),"en")
        val vocab=File(assets,"nets/sentence.txt").readLines().filter(String::isNotEmpty)
        val net=SentenceNet(File(assets,"nets/sentence.f16").readBytes())
        val sentence=Sentence(Phone(assets),net,vocab,model,0L to null)
        val quick=Sentence::class.java.getDeclaredMethod("quick",SentenceNet::class.java,String::class.java).apply{isAccessible=true}
        val heard=Sentence::class.java.getDeclaredField("heard").apply{isAccessible=true}
        val constructor=heard.type.getDeclaredConstructor(Int::class.javaPrimitiveType,FloatArray::class.java,List::class.java,Double::class.javaPrimitiveType).apply{isAccessible=true}
        val texts=listOf("","!","I’m","Hello. I’m here","one two three! four five","it's a test",
            "The quick brown fox jumps over the lazy dog","We are taking a local train",
            "a.𐐀’bc","a\u0301 b","😀 Hello","once more. a useful sentence", "I am not sure what the next word is",
            (0..35).joinToString(" "){vocab[it*131%vocab.size]},(0..101).joinToString(" "){vocab[it*67%vocab.size]},
            "a very long sentence. "+(0..17).joinToString(" "){vocab[it*173%vocab.size]})
        val hash=MessageDigest.getInstance("SHA-256");val buffer=ByteBuffer.allocate(4)
        fun add(value:Int){buffer.clear();buffer.putInt(value);hash.update(buffer.array())}
        var projected=0;var queries=0;var empty=0
        for(text in texts){
            val chance=quick.invoke(sentence,net,text) as FloatArray?
            if(chance==null){empty++;add(-1);continue}
            check(chance.size==model.words)
            add(chance.size);for(f in chance){add(f.toRawBits());projected++}
            heard.set(sentence,constructor.newInstance(1,chance,emptyList<Int>(),.55))
            for(range in listOf(0 until 1,718 until 1720,0 until model.words,model.words-100 until model.words)){
                val packed=(range.first.toLong() shl 32) or (range.last+1).toLong()
                for(prefix in listOf(0,2,5)){
                    val picks=sentence.completions(packed,prefix,1)
                    add(picks.size);picks.forEach{add(it)};queries++
                    check(sentence.completions(packed,prefix,2).isEmpty())
                }
            }
        }
        check(empty==2&&projected>0)
        println("Actual compiled Sentence inputs=${texts.size} empty=$empty projected_probability_bits=$projected top_six_queries=$queries digest=${HexFormat.of().formatHex(hash.digest())}; no worker/network/phone.")
    }
}
