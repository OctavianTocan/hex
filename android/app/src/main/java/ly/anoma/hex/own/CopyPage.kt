package ly.anoma.hex.own

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule

/** Settings › Copy from Hex: what happens, the way to the switch Android wants, and afterwards what was copied. */
@Composable
internal fun CopyPage() {
    val context = LocalContext.current
    val done = Copy.phase == Copy.Phase.Done
    if (done) {
        Label(pluralStringResource(R.plurals.own_copy_done, Copy.taken, Copy.taken), lines = Int.MAX_VALUE)
        if (Copy.missing.isNotEmpty())
            Label(stringResource(R.string.own_copy_missing, Copy.missing.joinToString(", ")), muted = true, size = 14, lines = Int.MAX_VALUE)
        Label(stringResource(R.string.own_copy_left), muted = true, size = 14, lines = Int.MAX_VALUE)
        return
    }
    Label(stringResource(if (Copy.phase == Copy.Phase.Failed) R.string.own_copy_failed else R.string.own_copy_how), lines = Int.MAX_VALUE)
    Card {
        Entry(stringResource(R.string.own_copy_open), stringResource(R.string.own_copy_open_detail), "↗", noteLines = Int.MAX_VALUE,
            action = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        Rule()
        // Android 13 and later grey the switch out for apps that didn't come from a store, until App info allows it.
        Entry(stringResource(R.string.own_copy_grey), stringResource(R.string.own_copy_grey_detail), "↗", noteLines = Int.MAX_VALUE,
            action = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            })
    }
}
