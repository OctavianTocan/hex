package ly.anoma.hex.own

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.ModelStore.State

/** Settings › Keyboard › Suggestions and rewriting: the two language models, each fetched only when asked for. */
@Composable
internal fun WritingPage() {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Language.words.store.refresh(context); Language.writer.store.refresh(context); Language.gemma.store.refresh(context) }
    PhoneWriterCard()
    if (!Language.able) { Card { Entry(stringResource(R.string.own_rewrite_unable), titleLines = 3) }; return }
    Card { Fetch(Language.words, R.string.own_words, R.string.own_words_detail) }
    Heading(R.string.own_local_writing)
    Card { Fetch(Language.writer, R.string.own_lfm, R.string.own_rewrite_detail) }
    Card { Fetch(Language.gemma, R.string.own_gemma, R.string.own_gemma_detail) }
    val lfm by Language.writer.store.state.collectAsState()
    val gemma by Language.gemma.store.state.collectAsState()
    if (lfm == State.Ready && gemma == State.Ready) {
        var large by remember { mutableStateOf(PhoneWriter.preferGemma(context)) }
        Heading(R.string.own_preferred_writer)
        Choice(listOf(R.string.own_lfm, R.string.own_gemma), if (large) 1 else 0) {
            large = it == 1
            PhoneWriter.preferGemma(context, large)
        }
    }
    Label(stringResource(R.string.own_writing_private), size = 14, muted = true, lines = Int.MAX_VALUE, mod = Modifier.padding(horizontal = 16.dp))
}

@Composable
private fun Fetch(model: Language, title: Int, detail: Int) {
    val context = LocalContext.current
    val state by model.store.state.collectAsState()
    var sure by remember { mutableStateOf(false) }
    // A gigabyte is not deleted by one touch in passing.
    LaunchedEffect(sure) { if (sure) { delay(4_000); sure = false } }
    var broken by remember { mutableStateOf(model.broken(context)) }
    val size = if (model.bytes < 1_000_000_000) stringResource(R.string.own_model_mb, model.store.megabytes)
        else stringResource(R.string.own_model_gb, model.bytes / 1_000_000_000f)
    val note = when (val now = state) {
        State.Available -> if (!model.roomy(context)) stringResource(R.string.own_writing_small, size) else size
        State.Ready -> stringResource(if (broken) R.string.own_writing_broken else R.string.own_writing_ready)
        State.WaitingForWifi -> stringResource(R.string.own_model_wifi, size)
        is State.Loading -> stringResource(R.string.own_model_loading, now.percent, size)
        is State.Retry -> stringResource(when (now.problem) {
            ModelStore.Problem.Connection -> R.string.own_model_offline
            ModelStore.Problem.Space -> R.string.own_model_space
            ModelStore.Problem.Server -> R.string.own_model_stopped
        }, size)
    }
    Column {
        Entry(stringResource(title), stringResource(detail) + "\n" + note, noteLines = Int.MAX_VALUE)
        Row(Modifier.padding(start = 4.dp, bottom = 4.dp)) {
            when (state) {
                State.Available -> Action(stringResource(R.string.own_writing_get)) { model.store.download(context) }
                State.Ready -> {
                    if (broken) Action(stringResource(R.string.own_model_again)) { model.forgive(context); broken = false }
                    Action(stringResource(if (sure) R.string.own_model_sure else R.string.own_model_delete)) {
                        if (sure) { model.delete(context); broken = false }
                        sure = !sure
                    }
                }
                State.WaitingForWifi -> {
                    Action(stringResource(R.string.own_model_mobile)) { model.store.useMobileData(context) }
                    Action(stringResource(R.string.own_model_stop)) { model.delete(context) }
                }
                is State.Loading -> Action(stringResource(R.string.own_model_stop)) { model.delete(context) }
                is State.Retry -> Action(stringResource(R.string.own_model_again)) { model.store.download(context) }
            }
        }
    }
}
