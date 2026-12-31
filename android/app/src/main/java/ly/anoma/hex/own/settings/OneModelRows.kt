package ly.anoma.hex.own

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ly.anoma.hex.Action
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.R
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.ModelStore.State

/** A download on its way: how far it is, and what can be done about it. */
@Composable
internal fun Downloading(store: ModelStore, state: State, name: String, stop: () -> Unit) {
    if (state == State.Ready || state == State.Available) return
    val context = LocalContext.current
    if (state is State.Loading) ProgressMeter(state.received, store.size)
    if (state == State.WaitingForWifi) Action(stringResource(R.string.own_model_mobile)) { store.useMobileData(context) }
    if (state is State.Retry) Action(stringResource(R.string.own_model_again)) { store.download(context) }
    ConfirmAction(stringResource(R.string.discard_model_download), name, stop)
}

/** Models that nothing uses any more, from before there was one for each task. The next change takes them too. */
@Composable
internal fun Spares(task: Task) {
    val context = LocalContext.current
    val (names, bytes) = remember(task.key, OneModel.changes) { OneModel.spare(context, task) }
    if (names.isEmpty()) return
    val all = names.joinToString()
    Card {
        Entry(stringResource(R.string.one_spare, all), noteLines = Int.MAX_VALUE)
        ConfirmAction(stringResource(R.string.one_spare_delete, size(bytes)), all) { OneModel.clearSpare(context, task) }
    }
}
