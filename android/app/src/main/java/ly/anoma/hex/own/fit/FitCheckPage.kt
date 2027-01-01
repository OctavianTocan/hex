package ly.anoma.hex.own

import android.text.InputType
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import ly.anoma.hex.own.hexColorResource as colorResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.anoma.hex.Action
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.typing.*

@Composable
internal fun FitCheckPage(profiles: ThumbProfiles, reason: String?, close: () -> Unit) {
    val context = LocalContext.current
    var run by remember { mutableStateOf<FitCheck?>(null) }
    var preview by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val body = preview
        if (uri != null && body != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { it.write(body.toByteArray()) } }.isSuccess
            }
            message = if (ok) "Summary saved." else "Could not save the summary."
        }
        preview = null
    }
    fun leave() { run?.stop(); run = null; preview = null; close() }
    DisposableEffect(Unit) { onDispose { run?.stop() } }
    Dialog(onDismissRequest = ::leave, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(colorResource(R.color.page)).safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val check = run
            Label("Check my fit",size = 22)
            if (check == null) {
                Label("Try the edges, then type six short words per available setting using h4x. Only this exercise counts taps. No messages, tap locations or history are saved. Your settings and practice stay unchanged.")
                Label("English QWERTY · ${profiles.active.ifEmpty { "Standard" }}. A Spanish dictionary can read this board. A separate Spanish layout cannot use this fit.",size = 14,muted = true)
                if (reason != null) Label(reason) else {
                    fun begin(spanish: Boolean) {
                        run = FitCheck(context,profiles,spanish).also { FitCheck.active = it }
                    }
                    Action("Start with English words") { begin(false) }
                    Action("Start with Spanish words") { begin(true) }
                }
                Action("Cancel",::leave)
            } else if (check.done) {
                if (preview == null) {
                    ReachSummary(check.regions())
                    Label(check.summary())
                    if (check.canRepeat) Action("Practice uncertain reaches") { check.repeatRegion() }
                    Action("Preview export") { preview = check.report() }
                    if (message.isNotEmpty()) Label(message)
                } else {
                    Label("Exactly what will be saved",size = 18)
                    Label(preview.orEmpty())
                    Label("Choose a local or cloud destination. Deleting this check cannot recall an exported copy.",size = 14)
                    Action("Choose destination") { save.launch("h4x-fit.txt") }
                    Action("Cancel export") { preview = null }
                }
                Action("Delete and close",::leave)
            } else {
                val heading = if (check.exploring) "Explore the keyboard" else check.progress
                Label(heading)
                if (!check.exploring) {
                    val at = check.position
                    val prompt = check.prompt
                    Label(prompt.take(at) + "│" + prompt.drop(at),size = 26)
                } else {
                    Label(if (check.trained) "Practice from ${check.profile}. A manual layout can differ from Standard."
                        else "No saved QWERTY practice. Only Standard modes are available.",size = 14)
                }
                Label(check.explanation,size = 15,mod = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                AndroidView(factory = { c ->
                    EditText(c).apply {
                        privateImeOptions = FitCheck.OPTION
                        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
                        isSaveEnabled = false
                        isLongClickable = false
                        isCursorVisible = false
                        importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
                        filters = arrayOf(android.text.InputFilter.LengthFilter(0))
                        hint = "Tap to open h4x"
                        post {
                            if (isAttachedToWindow && FitCheck.active === check) {
                                requestFocus()
                                c.getSystemService(InputMethodManager::class.java)?.showSoftInput(this,0)
                            }
                        }
                    }
                }, modifier = Modifier.fillMaxWidth().height(48.dp))
                if (check.exploring) Action("Start the check") { check.start() }
                else Row {
                    Action("Undo last",check::retry)
                    Action("Skip word",check::skip)
                }
                Action("Cancel and delete",::leave)
            }
        }
    }
}

@Composable
private fun ReachSummary(regions: List<FitCheck.Reach?>) {
    val ink = colorResource(R.color.ink)
    val accent = colorResource(R.color.accent)
    Label("First choices across all settings", size = 17)
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(90.dp)) {
        val pitch = size.width / 10f
        val row = size.height / 3f
        for ((i, keys) in listOf(10,9,7).withIndex()) for (k in 0 until keys) {
            val x = k + (10-keys)*.5f
            val zone = when { x < 3 -> 0; x >= 7 -> 2; else -> 1 }
            val reach = regions[zone]
            val tone = if (reach == null) ink.copy(alpha = .09f)
                else accent.copy(alpha = .18f + .72f * reach.misses / reach.total)
            drawRoundRect(tone, androidx.compose.ui.geometry.Offset(x*pitch+2.dp.toPx(),i*row+2.dp.toPx()),
                androidx.compose.ui.geometry.Size((pitch-4.dp.toPx()).coerceAtLeast(1f),row-4.dp.toPx()),
                androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
        }
    }
    for ((i, label) in listOf("Left","Middle","Right").withIndex()) {
        val r = regions[i]
        Label(if (r == null) "$label · Need at least 20 attempts"
            else "$label · ${r.misses}/${r.total} misses · ${r.left} to the left, ${r.right} to the right", size = 14)
    }
}
