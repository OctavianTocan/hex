package ly.anoma.hex.own

import androidx.compose.runtime.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ly.anoma.hex.R

/** Full builds continue straight through; a future asset-only bootstrap must
 * never describe missing offline models as installed. The hosted provider is
 * not enabled until its exact data is published and verified. */
@Composable
internal fun LeanTypingReadiness(){
    val context=LocalContext.current
    val chosen=LeanTyping.selectedGroups(context)
    var missing by remember(chosen){mutableStateOf<Pair<List<String>,Long>?>(null)}
    LaunchedEffect(chosen){missing=withContext(Dispatchers.IO){
        val absent=LeanTyping.missing(context)
        absent to absent.sumOf{LeanData.groups(context)[it]?.bytes?:0L}
    }}
    val (absent,bytes)=missing?:return
    if(absent.isEmpty())return
    val language=absent.filter{it.startsWith("dictionary-")||it.startsWith("phrase-")}
        .map{it.substringAfter('-')}.distinct().map{java.util.Locale.forLanguageTag(it).getDisplayLanguage(context.resources.configuration.locales[0])}
    Text(stringResource(R.string.lean_typing_missing),style=MaterialTheme.typography.titleSmall)
    if(bytes>0)Text(stringResource(R.string.lean_typing_required_size,android.text.format.Formatter.formatShortFileSize(context,bytes)),style=MaterialTheme.typography.bodyMedium)
    if(language.isNotEmpty())Text(language.joinToString(", "),style=MaterialTheme.typography.bodyMedium)
    Text(stringResource(R.string.lean_typing_missing_detail),style=MaterialTheme.typography.bodySmall)
}
