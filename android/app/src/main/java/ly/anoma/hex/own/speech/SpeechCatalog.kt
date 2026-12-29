package ly.anoma.hex.own

import android.content.Context
import ly.anoma.hex.speech.DictationLanguage

/** Bundled catalog and advice only. Reading either never selects or installs a model. */
internal object SpeechCatalog {
    private var read: List<Model>? = null

    @Synchronized fun all(context: Context): List<Model> = read ?: context.assets.open("models/own.txt").bufferedReader().useLines { lines ->
        lines.filter { it.isNotBlank() }.map {
            val part = it.split('\t')
            Model(part[0], part[1], part[2].toLong(), part[3], part[4], part[5].split(' '), part[6].toDoubleOrNull(), part[7] == "hint", part[8].toIntOrNull(),
                part[9].takeIf(String::isNotEmpty)?.let { language -> ErrorTest(language, part[10].ifEmpty { null }, part[11] == "letters") })
        }.toList()
    }.also { read = it }

    /** The Mac app's advice for this language, null while Automatic listens for it, best first (assets/models/advice.txt). */
    fun advice(context: Context, language: DictationLanguage?): List<Pair<Model, Badge>> {
        val code = language?.code ?: "auto"
        val line = context.assets.open("models/advice.txt").bufferedReader().useLines { lines -> lines.firstOrNull { it.startsWith("$code\t") } }
        return line.orEmpty().split('\t').drop(1).mapNotNull { choice ->
            val (id, badge) = choice.split(' ')
            all(context).firstOrNull { it.id == id }?.to(Badge.entries.firstOrNull { it.name == badge } ?: return@mapNotNull null)
        }
    }
}
