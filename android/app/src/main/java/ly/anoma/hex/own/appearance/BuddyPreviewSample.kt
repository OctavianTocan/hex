package ly.anoma.hex.own

import ly.anoma.hex.speech.Spoken

/** A synthetic greeting whose actual key positions exist in that layout. Nothing
 * from a real editor or personal vocabulary is used by the appearance preview. */
internal object BuddyPreviewSample {
    fun words(language:Spoken):List<String> = when(language){
        Spoken.English -> listOf("Hello","there","you")
        Spoken.Spanish -> listOf("Hola","mundo","sí")
        Spoken.German -> listOf("Hallo","hier","ja")
        Spoken.Norwegian -> listOf("Hei","der","du")
        Spoken.French -> listOf("Salut","ici","oui")
        Spoken.Italian -> listOf("Ciao","qui","sì")
        Spoken.Portuguese -> listOf("Olá","aqui","sim")
        Spoken.Russian -> listOf("Привет","там","да")
        Spoken.Hungarian -> listOf("Szia","itt","igen")
        Spoken.Swedish -> listOf("Hej","här","ja")
        Spoken.Turkish -> listOf("Merhaba","burada","evet")
        Spoken.Greek -> listOf("Γεια","εδώ","ναι")
        Spoken.Arabic -> listOf("مرحبا","هنا","نعم")
        Spoken.Korean -> listOf("안녕","여기","네")
        Spoken.Dutch -> listOf("Hallo","hier","ja")
        Spoken.Polish -> listOf("Hej","tutaj","tak")
        Spoken.Romanian -> listOf("Salut","aici","da")
        Spoken.Catalan -> listOf("Hola","aquí","sí")
        Spoken.Czech -> listOf("Ahoj","tady","ano")
        Spoken.Slovak -> listOf("Ahoj","tu","áno")
        Spoken.Croatian -> listOf("Bok","ovdje","da")
        Spoken.Slovenian -> listOf("Zdravo","tukaj","da")
        Spoken.Lithuanian -> listOf("Labas","čia","taip")
        Spoken.Latvian -> listOf("Sveiki","šeit","jā")
        Spoken.Danish -> listOf("Hej","her","ja")
        Spoken.Finnish -> listOf("Hei","täällä","kyllä")
        Spoken.Icelandic -> listOf("Halló","hér","já")
        Spoken.Indonesian -> listOf("Halo","sini","ya")
        Spoken.Malay -> listOf("Hai","sini","ya")
        Spoken.Filipino -> listOf("Kumusta","dito","oo")
        Spoken.Ukrainian -> listOf("Привіт","тут","так")
        Spoken.Bulgarian -> listOf("Здравей","тук","да")
        Spoken.Macedonian -> listOf("Здраво","тука","да")
        Spoken.Serbian -> listOf("Здраво","овде","да")
        Spoken.Hebrew -> listOf("שלום","כאן","כן")
        Spoken.Persian -> listOf("سلام","اینجا","بله")
        Spoken.Urdu -> listOf("سلام","یہاں","ہاں")
        Spoken.Vietnamese -> listOf("Xin chào","ở đây","vâng")
        Spoken.Hindi -> listOf("नमस्ते","यहाँ","हाँ")
        Spoken.Marathi -> listOf("नमस्कार","इथे","हो")
        Spoken.Nepali -> listOf("नमस्ते","यहाँ","हो")
        Spoken.Bengali -> listOf("নমস্কার","এখানে","হ্যাঁ")
        Spoken.Gujarati -> listOf("નમસ્તે","અહીં","હા")
        Spoken.Punjabi -> listOf("ਸਤ ਸ੍ਰੀ ਅਕਾਲ","ਇੱਥੇ","ਹਾਂ")
        Spoken.Tamil -> listOf("வணக்கம்","இங்கே","ஆம்")
        Spoken.Telugu -> listOf("నమస్తే","ఇక్కడ","అవును")
        Spoken.Kannada -> listOf("ನಮಸ್ಕಾರ","ಇಲ್ಲಿ","ಹೌದು")
        Spoken.Malayalam -> listOf("നമസ്കാരം","ഇവിടെ","അതെ")
        Spoken.Japanese -> listOf("こんにちは","ここ","はい")
    }
    fun keys(language:Spoken,actualRows:List<String>):String {
        val sample=when(language){
            Spoken.Icelandic -> "hallo" // the accent is on a held key
            Spoken.Portuguese -> "ola" // the accent is on a held key
            Spoken.Russian -> "привет"
            Spoken.Arabic -> "مرحبا"
            Spoken.Korean -> "ㅇㅏㄴㄴㅕㅇ"
            Spoken.Japanese -> "konnichiha"
            Spoken.Greek -> "γεια"
            else -> words(language).first().lowercase(java.util.Locale.ROOT)
        }
        val alphabet=actualRows.joinToString("")
        if(sample.all{alphabet.contains(it,ignoreCase=true)})return sample
        // For a future alternate layout, choose actual, well-separated visible caps
        // instead of silently playing a greeting with no character reactions.
        val rows=actualRows.filter{it.isNotEmpty()}
        return buildString {
            for((i,row) in rows.withIndex()){
                append(row[if(i%2==0)row.length/2 else row.length/4])
                if(i==rows.lastIndex&&row.length>1)append(row.last())
            }
        }
    }
}
