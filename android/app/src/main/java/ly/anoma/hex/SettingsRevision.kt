package ly.anoma.hex

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import ly.anoma.hex.own.KeyLook
import ly.anoma.hex.speech.ModelChoiceStore
import ly.anoma.hex.typing.AdaptiveTouchStore

@Composable
internal fun settingsRevision(context: Context): Int {
    // The activity and the IME write the same preferences.
    // Observe them even while trying the keyboard inside this page.
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val stores = listOf("speech", "typing", "thumb.profiles", AdaptiveTouchStore.FILE, ModelChoiceStore.FILE, KeyLook.FILE, "own", "own.typing", "own.tonette", "annotations").map { context.getSharedPreferences(it, Context.MODE_PRIVATE) }
        val profiles = context.getSharedPreferences("thumb.profiles", Context.MODE_PRIVATE)
        val changed = SharedPreferences.OnSharedPreferenceChangeListener { store, key ->
            if (store !== profiles || key == null || key == "revision" || key.startsWith("evidence:")) revision++
        }
        stores.forEach { it.registerOnSharedPreferenceChangeListener(changed) }
        onDispose { stores.forEach { it.unregisterOnSharedPreferenceChangeListener(changed) } }
    }
    return revision
}
