package ly.anoma.hex.own

// Shape-only replay deliberately leaves optional neural providers null. Any
// accidental invocation fails loudly rather than simulating their scores.
internal class SwipeNet {
    class Heard(val chances:Array<DoubleArray>)
    fun read(xs:DoubleArray,ys:DoubleArray,times:DoubleArray?,count:Int,keysX:DoubleArray,keysY:DoubleArray):Heard=error("unused")
    companion object { fun cost(chances:Array<DoubleArray>,codes:IntArray,n:Int,room:DoubleArray):Double=error("unused") }
}
internal class LetterNet { fun read(heard:SwipeNet.Heard):Array<DoubleArray> =error("unused") }
