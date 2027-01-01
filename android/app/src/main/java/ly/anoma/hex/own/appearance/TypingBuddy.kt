package ly.anoma.hex.own

import ly.anoma.hex.R

/** Optional original vector companions. No sound, assets, text, history or editor contents are needed. */
internal enum class TypingBuddy(val title: Int, val description: Int, val tint: Int, val shade: Int) {
    Off(R.string.buddy_off, R.string.buddy_off_help, 0, 0),
    Ripple(R.string.buddy_ripple, R.string.buddy_ripple_help, 0xff70d4ee.toInt(), 0xff347caf.toInt()),
    Hops(R.string.buddy_hops, R.string.buddy_hops_help, 0xff88d6a5.toInt(), 0xff398754.toInt()),
    Coral(R.string.buddy_coral, R.string.buddy_coral_help, 0xfff4a19c.toInt(), 0xffaa4d56.toInt()),
    Nimbus(R.string.buddy_nimbus, R.string.buddy_nimbus_help, 0xffc7d4ee.toInt(), 0xff6873a2.toInt()),
    Pollen(R.string.buddy_pollen, R.string.buddy_pollen_help, 0xffffce64.toInt(), 0xff976323.toInt()),
    Glimmer(R.string.buddy_glimmer, R.string.buddy_glimmer_help, 0xffc7b3ff.toInt(), 0xff7963bc.toInt());

    val artwork: BuddyArt.Kind? get() = when(this) {
        Off -> null; Ripple -> BuddyArt.Kind.RIPPLE; Hops -> BuddyArt.Kind.HOPS; Coral -> BuddyArt.Kind.CORAL
        Nimbus -> BuddyArt.Kind.NIMBUS; Pollen -> BuddyArt.Kind.POLLEN; Glimmer -> BuddyArt.Kind.GLIMMER
    }
    companion object {
        fun stored(name: String?) = entries.firstOrNull { it.name == name } ?: Off
    }
}

