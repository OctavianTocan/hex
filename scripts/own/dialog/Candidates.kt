package ly.anoma.hex.own
import ly.anoma.hex.typing.TypingModel
import java.io.File
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer

fun main(args:Array<String>){
    val (lang,corpus,dir,out)=args
    val assets=File(dir)
    val model=TypingModel.file(assets.resolve("typing/$lang.hextm"),lang)
    val gate=PhraseGate(model)
    val dialog=Conversation(ByteBuffer.wrap(assets.resolve("nets/dialog-$lang.bin").readBytes()),model)
    var offset=0
    var line=0
    DataOutputStream(BufferedOutputStream(File(out).outputStream())).use{ log ->
        File(corpus).forEachLine { row ->
            val w=row.split(' ')
            var start=0
            for(i in 1 until w.size){
                start+=w[i-1].length+1
                val before=row.take(start).takeLast(280)
                val word=w[i]
                val truth=row.substring(start)
                val checked=hashMapOf<List<String>,String?>()
                for(n in 0..minOf(word.length,9)){
                    val typed=word.take(n)
                    if(n!=0 && (model.index(typed)>=0||model.known(typed)))continue
                    for(c in dialog.options(before,typed,3)){
                        if(!checked.containsKey(c.words)) checked[c.words]=gate.validate(before,c.words,false)?.lowercase()
                        val s=checked[c.words]?:continue
                        if(!s.startsWith(typed)||s.length-n<4||s.split(' ').size!=c.words.size)continue
                        log.writeInt(line);log.writeInt(offset+start);log.writeInt(s.hashCode());log.writeInt(if(truth==s||truth.startsWith("$s "))1 else 0)
                        c.features.forEach(log::writeFloat)
                    }
                }
            }
            offset+=row.length;line++
        }
    }
    println("$lang $line $offset")
}
