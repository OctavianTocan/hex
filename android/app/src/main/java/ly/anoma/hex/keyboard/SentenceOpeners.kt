package ly.anoma.hex.keyboard

/** A cold start only. Once the draft contains text, Sentence.opening uses it. */
internal object SentenceOpeners {
    fun first(language: String) = when (language) {
        "en" -> "I have"
        "es" -> "Creo que"
        "de" -> "Ich habe"
        "fr" -> "Je suis"
        "pt" -> "Eu tenho"
        else -> null
    }
}
