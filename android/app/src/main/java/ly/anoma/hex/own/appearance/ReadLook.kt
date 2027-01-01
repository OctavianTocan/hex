package ly.anoma.hex.own

import android.content.Context
import ly.anoma.hex.R

/** Read-aloud only. Dictation and its recorder never read these keys. */
internal enum class ReadMotion(val title: Int) {
    Glow(R.string.read_motion_glow), Beads(R.string.read_motion_beads), Line(R.string.read_motion_line), Still(R.string.read_motion_still)
}
internal enum class ReadRailShape(val title: Int) {
    Capsule(R.string.read_shape_capsule), Soft(R.string.read_shape_soft)
}
internal enum class ReadColor(val title: Int) {
    Accent(R.string.read_color_accent), Ink(R.string.read_color_ink)
}

internal data class ReadLook(val motion: ReadMotion = ReadMotion.Glow, val shape: ReadRailShape = ReadRailShape.Capsule,
                             val color: ReadColor = ReadColor.Accent, val size: Int = 100) {
    fun save(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("readMotion",motion.name).putString("readShape",shape.name)
            .putString("readColor",color.name).putInt("readTextSize",size.coerceIn(TEXT_SIZE)).apply()
    }
    companion object {
        const val FILE = "own.moves"
        val TEXT_SIZE = 85..130
        fun from(context: Context): ReadLook {
            val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            fun <E:Enum<E>> read(choices: List<E>, key: String, fallback: E): E =
                choices.firstOrNull { it.name == p.getString(key,null) } ?: fallback
            return ReadLook(read(ReadMotion.entries,"readMotion",ReadMotion.Glow),
                read(ReadRailShape.entries,"readShape",ReadRailShape.Capsule),
                read(ReadColor.entries,"readColor",ReadColor.Accent),p.getInt("readTextSize",100).coerceIn(TEXT_SIZE))
        }
    }
}
