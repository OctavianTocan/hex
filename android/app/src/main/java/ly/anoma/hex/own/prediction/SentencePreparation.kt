package ly.anoma.hex.own

import java.util.regex.Pattern

/** The existing built-in context and rank preparation, with bounded local
 * scratch. No new retained editor text, model state or ranking policy. */
internal object SentencePreparation {
    fun lastIds(text:String,numbers:Map<String,Int>,word:Pattern):IntArray? {
        val start=text.indexOfLast{it in ".!?\n"}+1
        val matcher=word.matcher(text).region(start,text.length)
        if(!matcher.find())return null
        // Store only the ranges of the last REACH matches; materialize the
        // same spellings/known IDs only for those the model will read.
        val reach=SentenceNet.REACH
        val bounds=IntArray(reach*2)
        var at=0;var count=0
        do {
            bounds[at*2]=matcher.start();bounds[at*2+1]=matcher.end()
            if(++at==reach)at=0
            if(count<reach)count++
        }while(matcher.find())
        val first=if(count==reach)at else 0
        return IntArray(count){i->
            val n=(first+i)%reach
            val spelling=text.substring(bounds[n*2],bounds[n*2+1]).replace('’','\'')
            numbers[spelling]?:numbers[spelling.lowercase()]?:-1
        }
    }

    /** Same strict stable insertion and callback order, without boxing
     * rejected/displaced candidates. All production limits are positive. */
    inline fun best(chances:FloatArray,most:Int,among:IntRange,fits:(Int)->Boolean={true}):List<Int> {
        val top=IntArray(most)
        var count=0
        for(word in among){
            val chance=chances[word]
            if(chance==0f||count==most&&chance<=chances[top[count-1]]||!fits(word))continue
            var at=0
            // Use the original strict comparison (including NaN and ties),
            // not a reversed >= predicate which differs on nonfinite scores.
            while(at<count&&!(chances[top[at]]<chance))at++
            if(at>=most)continue
            for(i in minOf(count,most-1) downTo at+1)top[i]=top[i-1]
            top[at]=word
            if(count<most)count++
        }
        return List(count){top[it]}
    }
}
