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
import androidx.compose.ui.res.stringResource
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
            message = if (ok) context.getString(R.string.fit_result_saved) else context.getString(R.string.fit_result_save_failed)
        }
        preview = null
    }
    fun leave() { run?.stop(); run = null; preview = null; close() }
    DisposableEffect(Unit) { onDispose { run?.stop() } }
    Dialog(onDismissRequest = ::leave, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(colorResource(R.color.page)).safeDrawingPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val check = run
            Label(stringResource(R.string.fit_check),size = 22)
            if (check == null) {
                Label(stringResource(R.string.fit_check_intro))
                Label(stringResource(R.string.fit_check_board,profiles.active.ifEmpty{context.getString(R.string.voice_standard)}),size = 14,muted = true)
                if (reason != null) Label(reason) else {
                    fun begin(spanish: Boolean) {
                        run = FitCheck(context,profiles,spanish).also { FitCheck.active = it }
                    }
                    Action(stringResource(R.string.fit_check_english)) { begin(false) }
                    Action(stringResource(R.string.fit_check_spanish)) { begin(true) }
                }
                Action(stringResource(R.string.fit_cancel),::leave)
            } else if (check.done) {
                if (preview == null) {
                    ReachSummary(check.regions())
                    Label(check.summary())
                    if (check.canRepeat) Action(stringResource(R.string.fit_check_repeat)) { check.repeatRegion() }
                    Action(stringResource(R.string.fit_check_preview)) { preview = check.report() }
                    if (message.isNotEmpty()) Label(message)
                } else {
                    Label(stringResource(R.string.fit_check_saved_what),size = 18)
                    Label(preview.orEmpty())
                    Label(stringResource(R.string.fit_check_export_note),size = 14)
                    Action(stringResource(R.string.fit_check_destination)) { save.launch("h4x-fit.txt") }
                    Action(stringResource(R.string.fit_check_cancel_export)) { preview = null }
                }
                Action(stringResource(R.string.fit_check_delete_close),::leave)
            } else {
                val heading = if (check.exploring) stringResource(R.string.fit_check_explore) else check.progress
                Label(heading)
                if (!check.exploring) {
                    val at = check.position
                    val prompt = check.prompt
                    Label(prompt.take(at) + "│" + prompt.drop(at),size = 26)
                } else {
                    Label(if (check.trained) stringResource(R.string.fit_check_practice_from,check.profile)
                        else stringResource(R.string.fit_check_no_practice),size = 14)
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
                        hint = c.getString(R.string.fit_check_open_hint)
                        post {
                            if (isAttachedToWindow && FitCheck.active === check) {
                                requestFocus()
                                c.getSystemService(InputMethodManager::class.java)?.showSoftInput(this,0)
                            }
                        }
                    }
                }, modifier = Modifier.fillMaxWidth().height(48.dp))
                if (check.exploring) Action(stringResource(R.string.fit_check_start)) { check.start() }
                else Row {
                    Action(stringResource(R.string.fit_check_undo),check::retry)
                    Action(stringResource(R.string.fit_check_skip_word),check::skip)
                }
                Action(stringResource(R.string.fit_check_cancel_delete),::leave)
            }
        }
    }
}

@Composable
private fun ReachSummary(regions: List<FitCheck.Reach?>) {
    val ink = colorResource(R.color.ink)
    val accent = colorResource(R.color.accent)
    Label(stringResource(R.string.fit_check_first_choices), size = 17)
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
    for ((i, label) in listOf(R.string.fit_region_left,R.string.fit_region_middle,R.string.fit_region_right).withIndex()) {
        val r = regions[i]
        Label(if (r == null) stringResource(R.string.fit_check_minimum,stringResource(label))
            else stringResource(R.string.fit_check_region,stringResource(label),r.misses,r.total,r.left,r.right), size = 14)
    }
}
