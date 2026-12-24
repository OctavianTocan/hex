package ly.anoma.hex.own

import java.io.ByteArrayOutputStream

/**
 * A resource table, the file in which Android looks an app's colours up, made while the app runs. What it holds takes the
 * place of the app's own values everywhere: in layouts, in styles and in code. ResourceTypes.h of the platform describes
 * its shape.
 */
internal class ThemeTable(private val packageName: String) {
    private class Value(val id: Int, val type: String, val name: String, val kind: Int, val day: Int, val night: Int)

    private val values = mutableListOf<Value>()

    fun colour(id: Int, name: String, day: Int, night: Int) {
        values += Value(id, "color", name, COLOUR, day, night)
    }

    fun flag(id: Int, name: String, day: Boolean, night: Boolean) {
        values += Value(id, "bool", name, FLAG, if (day) -1 else 0, if (night) -1 else 0)
    }

    fun bytes(): ByteArray {
        val types = values.groupBy { it.id ushr 16 and 0xff }.toSortedMap()
        val typeNames = strings((1..types.lastKey()).map { types[it]?.first()?.type ?: "unused$it" })
        val names = strings(values.map { it.name })
        val head = Bytes().u32(values.first().id ushr 24)
        repeat(128) { head.u16(packageName.getOrNull(it)?.takeIf { _ -> it < 127 }?.code ?: 0) }
        head.u32(PACKAGE_HEAD).u32(types.lastKey()).u32(PACKAGE_HEAD + typeNames.size).u32(values.size).u32(0)
        val body = Bytes().add(typeNames).add(names)
        types.forEach { (type, own) ->
            body.add(changes(type, own))
            // Values for this version of Android and later win over the app's own, which name no version, or an earlier one.
            body.add(entries(type, own, night = false)).add(entries(type, own, night = true))
        }
        return chunk(0x0002, Bytes().u32(1), Bytes().add(strings(emptyList())).add(chunk(0x0200, head, body)))
    }

    /** Which changes of the phone's setup can give each entry another value: its night mode. */
    private fun changes(type: Int, own: List<Value>): ByteArray {
        val flags = IntArray(count(own))
        own.forEach { flags[it.id and 0xffff] = 0x0200 or 0x0400 }
        val body = Bytes()
        flags.forEach(body::u32)
        return chunk(0x0202, Bytes().u8(type).u8(0).u16(2).u32(flags.size), body)
    }

    private fun entries(type: Int, own: List<Value>, night: Boolean): ByteArray {
        val places = IntArray(count(own)) { -1 }
        val entries = Bytes()
        own.forEach {
            places[it.id and 0xffff] = entries.size
            entries.u16(8).u16(0).u32(values.indexOf(it))
            entries.u16(8).u8(0).u8(it.kind).u32(if (night) it.night else it.day)
        }
        val head = Bytes().u8(type).u8(0).u16(0).u32(places.size).u32(TYPE_HEAD + 4 * places.size)
        // The phones these values are for: everything open except the version, and at night the night mode.
        head.u32(CONFIG).zeros(20).u16(31).u16(0).u8(0).u8(if (night) 0x20 else 0).zeros(CONFIG - 30)
        val body = Bytes()
        places.forEach(body::u32)
        return chunk(0x0201, head, body.add(entries))
    }

    private fun count(own: List<Value>) = own.maxOf { it.id and 0xffff } + 1

    private fun strings(all: List<String>): ByteArray {
        val places = Bytes()
        val words = Bytes()
        all.forEach { word ->
            places.u32(words.size)
            words.u16(word.length)
            word.forEach { words.u16(it.code) }
            words.u16(0)
        }
        if (words.size % 4 != 0) words.u16(0)
        val start = if (all.isEmpty()) 0 else POOL_HEAD + places.size
        return chunk(0x0001, Bytes().u32(all.size).u32(0).u32(0).u32(start).u32(0), places.add(words))
    }

    private fun chunk(kind: Int, head: Bytes, body: Bytes): ByteArray =
        Bytes().u16(kind).u16(8 + head.size).u32(8 + head.size + body.size).add(head).add(body).all()

    private class Bytes {
        private val out = ByteArrayOutputStream()
        val size get() = out.size()
        fun u8(value: Int) = apply { out.write(value) }
        fun u16(value: Int) = u8(value and 0xff).u8(value ushr 8 and 0xff)
        fun u32(value: Int) = u16(value and 0xffff).u16(value ushr 16)
        fun zeros(count: Int) = apply { repeat(count) { u8(0) } }
        fun add(more: ByteArray) = apply { out.write(more, 0, more.size) }
        fun add(more: Bytes) = add(more.all())
        fun all(): ByteArray = out.toByteArray()
    }

    private companion object {
        const val COLOUR = 0x1c
        const val FLAG = 0x12
        const val CONFIG = 64
        const val PACKAGE_HEAD = 288
        const val TYPE_HEAD = 84
        const val POOL_HEAD = 28
    }
}
