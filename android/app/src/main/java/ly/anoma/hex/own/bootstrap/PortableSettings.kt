package ly.anoma.hex.own

internal object PortableSettings {
    /** What belongs to one phone or one version only, or says how long a recording on it stays. */
    private val localFiles = setOf("own.stats", "thumb.profiles", "adaptiveTouch", "own-starts", "own-keyboard-starts", "own-assistant", "own-updates", "own-language",
        "own-ears", "modelChoice", "own.voice", "own.fixes", "setup", "models", "feedback", "meetings", "annotations", SettingsFile.PENDING)
    fun includes(file: String) = file !in localFiles

    fun portable(file: String, key: String) = when (file) {
        "typing" -> key !in setOf("importedWordsCount", "importedWordsRevision", "importedWords", "voiceOnly",
            "clipboardHistory", "fastTapsGain")
        // An imported configuration must never grant editor-preview consent.
        "own.moves" -> key !in setOf("liveCursor", "liveCompose", "liveCursorConsent", "liveComposeConsent")
        "speech" -> key !in setOf("fieldWords", "fieldGrant")
        "own.look" -> key != "photo"
        // An imported configuration must never let text go to another app.
        "own.typing" -> key != SystemSpelling.KEY
        else -> true
    }
}
