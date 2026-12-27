package ly.anoma.hex.updates

import android.os.Bundle
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ly.anoma.hex.*
import ly.anoma.hex.R
import ly.anoma.hex.updates.Updates.Phase

/** A separate, dismissible window. Never route a keyboard tap through the app's mandatory update screen. */
class KeyboardUpdate : ComponentActivity() {
    private var requested = false
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requested = savedInstanceState?.getBoolean("asked") ?: false
        Updates.prepare(this)
        setContent {
            HexTheme {
                val release = Updates.offer.collectAsState().value
                if (release == null) {
                    LaunchedEffect(Unit) { finish() }
                } else {
                    val phase = Updates.phase.collectAsState().value
                    val percent = Updates.percent.collectAsState().value
                    Card {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Label(stringResource(R.string.own_update_title), size = 20, weight = FontWeight.SemiBold)
                            Label(stringResource(R.string.update_recap, release.name,
                                Formatter.formatShortFileSize(this@KeyboardUpdate, release.size)), muted = true)
                            Label(when (phase) {
                                Phase.Ready -> stringResource(R.string.install_note)
                                Phase.Asking -> stringResource(R.string.own_update_allow)
                                Phase.Loading -> if (percent > 0) stringResource(R.string.own_update_loading, percent)
                                    else stringResource(R.string.own_update_downloading)
                                Phase.Installing -> stringResource(R.string.update_while_installing)
                                Phase.Offline -> stringResource(R.string.own_update_offline)
                                Phase.Failed -> stringResource(if (Updates.full) R.string.own_update_full else R.string.own_update_failed)
                            }, size = 14)
                            Rule()
                            if (phase != Phase.Loading && phase != Phase.Installing) {
                                Entry(stringResource(if (phase == Phase.Asking) R.string.own_update_let
                                    else R.string.own_update_do), value = "", action = {
                                    requested = !Updates.allowed(this@KeyboardUpdate)
                                    Updates.install(this@KeyboardUpdate)
                                })
                            }
                            Entry(stringResource(R.string.keep_typing), value = "", action = { finish() })
                        }
                    }
                }
            }
        }
        window.setLayout((resources.displayMetrics.widthPixels * .91f).toInt()
            .coerceAtMost((440 * resources.displayMetrics.density).toInt()), -2)
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("asked", requested)
        super.onSaveInstanceState(outState)
    }
    override fun onResume() {
        super.onResume()
        Updates.panel = true
        if (requested && Updates.phase.value == Phase.Asking && Updates.allowed(this)) {
            requested = false
            Updates.install(this)
        }
    }
    override fun onPause() { Updates.panel = false; super.onPause() }
}
