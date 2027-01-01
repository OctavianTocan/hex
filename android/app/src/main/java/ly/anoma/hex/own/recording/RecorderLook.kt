package ly.anoma.hex.own

import android.content.Context

/** Overlay controls stay one 54dp row high; size adjusts the timer's room, never the Stop touch target. */
internal class RecorderLook(context:Context) {
    private val saved=context.getSharedPreferences(FILE,Context.MODE_PRIVATE)
    var width:Int
        get()=saved.getInt("width",DEFAULT).coerceIn(WIDTH)
        set(value){saved.edit().putInt("width",value.coerceIn(WIDTH)).apply()}
    var opacity:Int
        get()=saved.getInt("opacity",100).coerceIn(OPACITY)
        set(value){saved.edit().putInt("opacity",value.coerceIn(OPACITY)).apply()}
    companion object {
        const val FILE = "own.recorder"
        const val DEFAULT = 136
        val WIDTH = 124..184
        val OPACITY = 65..100
        const val EXPANDED=306
    }
}
