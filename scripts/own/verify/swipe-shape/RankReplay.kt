package ly.anoma.hex.typing

import kotlin.random.Random

fun main(){
    val rng=Random(170123);var calls=0;var elements=0L
    for(n in listOf(0,1,2,3,7,8,15,16,31,32,63,64,80,127,128,255,256,399,400,511,512,1023,1024,1499,1500,3000,4097,8193)){
        for(pattern in 0..7){
            val costs=DoubleArray(n){i->when(pattern){
                0->0.0;1->i.toDouble();2->-i.toDouble();3->rng.nextInt(-8,9).toDouble();4->rng.nextDouble(-1000.0,1000.0)
                5->listOf(Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY,-0.0,0.0,1.0,-1.0)[i%7]
                6->Double.fromBits(rng.nextLong());else->rng.nextInt(0,100).toDouble()
            }}
            val sorted=costs.indices.sortedWith(compareBy{costs[it]})
            for(limit in listOf(0,1,4,80,400,1500,n,n+1).distinct()){
                val expected=sorted.take(limit).toIntArray();val actual=SwipeDecoder.rankedIndices(costs,limit)
                check(expected.contentEquals(actual));calls++;elements+=actual.size
            }
        }
    }
    check(runCatching{SwipeDecoder.rankedIndices(doubleArrayOf(1.0),-1)}.exceptionOrNull() is IllegalArgumentException)
    println("$calls exact stable primitive ranked prefixes, $elements returned indices, zero/invalid limit and exceptional Double controls")
}
