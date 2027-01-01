package ly.anoma.hex.speech
// The fixture only calls parser/TypingTerms. These signatures resolve other
// unused methods during compilation; no Android context or stored words are read.
internal data class WordReplacement(val heard: String, val write: String)
internal data class DictationFix(val heard: String, val meant: String)
