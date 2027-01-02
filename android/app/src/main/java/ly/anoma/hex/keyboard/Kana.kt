package ly.anoma.hex.keyboard

internal object Kana {
    val groups = listOf("あいうえお","かきくけこ","さしすせそ","たちつてと","なにぬねの",
        "はひふへほ","まみむめも","やゃゆゅよ","らりるれろ","わをんーっ")
    private val syllables = buildMap<String,String> {
        val rows = listOf("","k","s","t","n","h","m","y","r","w","g","z","d","b","p","x")
        val kana = groups.take(7) + listOf("やいゆえよ","らりるれろ","わゐうゑを","がぎぐげご",
            "ざじずぜぞ","だぢづでど","ばびぶべぼ","ぱぴぷぺぽ","ぁぃぅぇぉ")
        rows.forEachIndexed { i,row ->
            "aiueo".forEachIndexed { j,v -> put(row+v,kana[i][j].toString()) }
        }
        put("shi","し"); put("chi","ち"); put("tsu","つ"); put("fu","ふ"); put("ji","じ")
        put("nn","ん"); put("xtsu","っ"); put("ltsu","っ"); put("vu","ゔ")
        // Common alternate spellings and small kana. These are local phonetic
        // spelling facts, not an added kanji dictionary or ranking model.
        put("xtu","っ");put("ltu","っ")
        "aiueo".forEachIndexed{i,v->put("l$v","ぁぃぅぇぉ"[i].toString())}
        "auo".forEachIndexed{i,v->val small="ゃゅょ"[i];put("ly$v",small.toString());put("tch$v","っち$small")}
        for((raw,kana) in listOf("fa" to "ふぁ","fi" to "ふぃ","fe" to "ふぇ","fo" to "ふぉ","va" to "ゔぁ","vi" to "ゔぃ","ve" to "ゔぇ","vo" to "ゔぉ","she" to "しぇ","che" to "ちぇ","je" to "じぇ"))put(raw,kana)
        for ((stem,base) in listOf("ky" to "き","sh" to "し","sy" to "し","ch" to "ち","ty" to "ち",
            "ny" to "に","hy" to "ひ","my" to "み","ry" to "り","gy" to "ぎ","j" to "じ","by" to "び","py" to "ぴ","xy" to ""))
            "auo".forEachIndexed { i,v -> put(stem+v,base+"ゃゅょ"[i]) }
    }
    fun roman(s: String): String {
        syllables[s]?.let { return it }
        if (s.length == 2 && s[0] == s[1] && s[0] in "kstpbgdzchfjmr") return "っ"+s.last()
        if (s.length == 2 && s.first() == 'n' && s.last() !in "aiueoy") return "ん"+s.last()
        return s
    }
    private val words = mapOf("きょう" to "今日","あした" to "明日","きのう" to "昨日","わたし" to "私",
        "ひと" to "人","ともだち" to "友達","じかん" to "時間","にほん" to "日本","にほんご" to "日本語",
        "えき" to "駅","いえ" to "家","でんしゃ" to "電車","みず" to "水","あめ" to "雨","はな" to "花",
        "やま" to "山","かわ" to "川","がっこう" to "学校","しごと" to "仕事","とうきょう" to "東京",
        "いく" to "行く","いきます" to "行きます","たべる" to "食べる","みる" to "見る","かえる" to "帰る",
        "あう" to "会う","おおきい" to "大きい","ちいさい" to "小さい","すき" to "好き","なまえ" to "名前")
    fun choices(before: String): List<String> {
        val reading = before.takeLastWhile { it in 'ぁ'..'ゖ' || it == 'ー' || it == 'n' }.takeLast(32)
        if (reading.isEmpty()) return emptyList()
        val hira = reading.replace('n','ん')
        val kata = hira.map { if (it in 'ぁ'..'ゖ') it+96 else it }.joinToString("")
        var rest = hira
        val mixed = buildString {
            while (rest.isNotEmpty()) {
                val match = words.keys.filter { rest.startsWith(it) }.maxByOrNull { it.length }
                append(if (match == null) rest.first().toString() else words.getValue(match))
                rest = rest.drop(match?.length ?: 1)
            }
        }
        val variants = listOf("かが","きぎ","くぐ","けげ","こご","さざ","しじ","すず","せぜ","そぞ","ただ","ちぢ",
            "つづっ","てで","とど","はばぱ","ひびぴ","ふぶぷ","へべぺ","ほぼぽ","やゃ","ゆゅ","よょ","あぁ","いぃ","うぅゔ","えぇ","おぉ")
        val cycle = variants.firstOrNull { hira.last() in it }
        val voiced = cycle?.let { hira.dropLast(1)+it[(it.indexOf(hira.last())+1)%it.length] } ?: hira
        return listOf(reading,voiced,kata,mixed,hira)
    }
}
