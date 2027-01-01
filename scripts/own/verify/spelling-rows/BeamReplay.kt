package ly.anoma.hex.typing

import kotlin.random.Random

fun main(){
    val rng=Random(170130);val counts=IntArray(512);var cases=0;var indices=0L
    for(size in listOf(0,1,2,3,7,31,32,63,64,65,66,100,127,128,255,256,511,512,1024,4096,12000))for(pattern in 0..11)repeat(4){seed->
        val ranks=IntArray(size){i->when(pattern){
            0->0;1->511;2->i%512;3->511-i%512;4->rng.nextInt(0,512);5->rng.nextInt(0,8)
            6->if(i==size/2)512 else rng.nextInt(0,512);7->if(i==size/2)-1 else rng.nextInt(0,512)
            8->if(i%3==0)Int.MAX_VALUE else Int.MIN_VALUE;9->(i+seed)%3;10->rng.nextInt(-500,1000);else->rng.nextInt(20,40)
        }}
        val expected=ranks.indices.sortedBy{ranks[it]}.take(64).toIntArray()
        val actual=SpellingChoices.rankedBeamIndices(size,counts){ranks[it]}
        check(expected.contentEquals(actual));cases++;indices+=actual.size
    }
    println("$cases exact bounded beam rankings, $indices returned indices, repeated scratch reuse and out-of-range fallback, stable ties and cutoff")
}
