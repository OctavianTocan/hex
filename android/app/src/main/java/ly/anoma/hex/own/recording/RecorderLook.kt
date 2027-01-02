package ly.anoma.hex.own

import android.content.Context
import ly.anoma.hex.R

internal enum class RecorderStyle(val title:Int,val note:Int){
    Classic(R.string.recorder_style_classic,R.string.recorder_style_classic_note),
    Signal(R.string.recorder_style_signal,R.string.recorder_style_signal_note);
}

/** Overlay controls stay one 54dp row high; size adjusts the timer's room, never the Stop touch target. */
internal class RecorderLook(context:Context) {
    private val saved=context.getSharedPreferences(FILE,Context.MODE_PRIVATE)
    var style:RecorderStyle
        get()=RecorderStyle.entries.firstOrNull{it.name==saved.getString("style",null)}?:RecorderStyle.Classic
        set(value){saved.edit().putString("style",value.name).apply()}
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
