package ly.anoma.hex.updates

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.ViewGroup.LayoutParams
import androidx.compose.ui.platform.ComposeView
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import ly.anoma.hex.HexTheme
import ly.anoma.hex.MainActivity
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.StripNotice
import ly.anoma.hex.own.AnnotateLink
import ly.anoma.hex.own.MeetingStore

/** New versions of our own Hex, from our own server. Android only takes one that carries this version's signature.
 * The app offers the update, which can be skipped; the keyboard goes on working. Left alone, the
 * phone updates it at night: replacing the app closes an open keyboard, so never while someone may be typing. */
internal object Updates {
    val keywords get() = listOf(R.string.own_update_auto, R.string.own_update_check)
    enum class Phase { Ready, Asking, Loading, Installing, Offline, Failed }
    /** What is known about our version: [Unknown] is a check that didn't reach the server. */
    enum class Check { None, Running, Current, Available, Unknown }

    val offer = MutableStateFlow<Release?>(null)
    /** Independent explicit compact offer, including the same installed full
     * version. Legacy full clients still see only the ordinary newer APK. */
    val compactOffer = MutableStateFlow<Release?>(null)
    val choice = MutableStateFlow(UpdateChoice())
    val phase = MutableStateFlow(Phase.Ready)
    val check = MutableStateFlow(Check.None)
    val percent = MutableStateFlow(0)
    /** What Android said when it didn't install a version. */
    val why = MutableStateFlow("")
    /** What this version brought, until the person has seen it. A first installation brings nothing new. */
    val brought = MutableStateFlow(emptyList<News>())
    /** The versions before those, to read on without looking for the changelog. */
    val earlier = MutableStateFlow(emptyList<News>())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "h4x updates") }
    private const val MINUTE = 60_000L
    private const val TEN_MINUTES = 10 * MINUTE
    private const val JOB = 7101
    private var loaded = false
    /** The keyboard's field now, unless it is a password field. */
    private var keyboard: ((StripNotice?) -> Unit)? = null
    @Volatile private var session = 0
    @Volatile private var scheduled = false
    @Volatile private var fullFallbackWork=false
    /** Android's question for the first installation shows only over an open app. */
    @Volatile private var open = false

    @Volatile var panel = false
    fun prepare(context: Context) = load(context.applicationContext)
    fun leftKeyboard() { keyboard = null }
    fun closed() { open = false }

    private fun kept(c: Context) = c.getSharedPreferences("own-updates", Context.MODE_PRIVATE)
    fun installed(c: Context) = c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode
    fun automatic(c: Context) = kept(c).getBoolean("automatic", true)
    fun setAutomatic(c: Context, on: Boolean) { kept(c).edit().putBoolean("automatic", on).apply(); plan(c) }
    fun allowed(c: Context) = c.packageManager.canRequestPackageInstalls()
    private fun fits(c: Context, r: Release) = r.takeIf { it.code > installed(c) && it.minSdk <= Build.VERSION.SDK_INT }
    private fun compactFits(c:Context,r:Release)=r.takeIf{
        !ly.anoma.hex.own.NativeFeatures.starter&&ly.anoma.hex.own.V3AssetTransfer.available&&it.starter!=null&&
            it.code>=installed(c)&&it.minSdk<=Build.VERSION.SDK_INT
    }

    /** What the server said last, so a newer version is known from the first moment and without a connection. */
    @Synchronized private fun load(c: Context) {
        if (loaded) return
        loaded = true
        choice.value = UpdateChoice(skipped = kept(c).getString("skipped", null))
        val said = runCatching { Release(org.json.JSONObject(kept(c).getString("release", null)!!)) }.getOrNull()
        offer.value = said?.let { fits(c, it) }
        compactOffer.value=said?.let{compactFits(c,it)}
        if (offer.value == null) Server(c).clear()
        val before = kept(c).getLong("seen", 0)
        // From this package itself: the server's last answer can be older than what is installed, or missing, and then the
        // news were skipped and still counted as read.
        val now = installed(c)
        if (before != 0L && before < now) {
            val all = ly.anoma.hex.own.packagedReleases(c).filter { it.code <= now && it.notes.isNotEmpty() }.map { News(it.code, it.name, it.notes) }
            brought.value = all.filter { it.code > before }
            earlier.value = all.filter { it.code <= before }
        }
        if (brought.value.isEmpty()) seen(c)
        plan(c)
    }

    fun skip(context: Context, release: Release) {
        val c = context.applicationContext
        if (offer.value?.key != release.key) return
        choice.value = choice.value.skip(release.key)
        kept(c).edit().putString("skipped", release.key).apply()
        if (phase.value == Phase.Asking) ready()
        keyboard?.invoke(notice(c))
    }

    fun seen(c: Context) {
        kept(c).edit().putLong("seen", installed(c)).apply()
        brought.value = emptyList()
        earlier.value = emptyList()
    }

    private fun plan(c: Context) {
        val jobs = c.getSystemService(JobScheduler::class.java)
        if (!automatic(c)) return jobs.cancel(JOB)
        if (jobs.getPendingJob(JOB) != null) return
        jobs.schedule(JobInfo.Builder(JOB, ComponentName(c, Quietly::class.java)).setPeriodic(6 * 60 * MINUTE)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setRequiresDeviceIdle(true).build())
    }

    private fun due(c: Context, minutes: Int) = System.currentTimeMillis() - kept(c).getLong("checked", 0) !in 0..minutes * MINUTE

    fun appOpened(context: Context) {
        val c = context.applicationContext
        load(c)
        open = true
        if (context is MainActivity && context.findViewById<ComposeView>(R.id.own_update) == null)
            context.addContentView(ComposeView(context).apply { id = R.id.own_update; setContent { HexTheme { UpdateOver(context) } } },
                LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        FeatureDelivery.reconcile(c)
        FeatureDelivery.resumePermission(c)
        if (phase.value == Phase.Asking && allowed(c)) install(c,fullFallbackWork) else lookIfDue(c)
    }

    /** The last try ended for want of room, not at Android. */
    @Volatile var full = false
        private set

    /** At most every ten minutes, also while the app stays on the screen. */
    fun lookIfDue(c: Context) { if (due(c, 10) && !lately()) look(c) }

    /** When it last looked, whatever came of it: a server that doesn't answer isn't asked again with every field. */
    private var looked = -TEN_MINUTES
    private fun lately() = android.os.SystemClock.elapsedRealtime() - looked < TEN_MINUTES

    fun keyboardShown(context: Context, secure: Boolean, show: (StripNotice?) -> Unit) {
        if (secure) { keyboard = null; show(null); return }
        val c = context.applicationContext
        load(c)
        keyboard = show
        show(notice(c))
        if (due(c, 6 * 60) && !lately()) look(c)
    }

    private fun notice(c: Context): StripNotice? {
        val r = offer.value ?: return null
        if (!choice.value.automatic(r.key) || kept(c).getInt("corner", 0) == 2) return null
        return StripNotice(c.getString(R.string.own_update_strip) + " · " + r.name, "", tap = {
            c.startActivity(Intent(c, KeyboardUpdate::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }, dismiss = {})
    }

    fun look(context: Context, manual: Boolean = false) {
        val c = context.applicationContext
        load(c)
        if (manual) choice.value = choice.value.reopen()
        looked = android.os.SystemClock.elapsedRealtime()
        check.value = Check.Running
        worker.execute {
            val new = try { ask(c) } catch (_: Exception) { check.value = Check.Unknown; null }
            c.mainExecutor.execute { keyboard?.invoke(notice(c)) }
            // Already here when the person taps Update. On mobile data only that tap downloads it.
            if (new != null && !ly.anoma.hex.own.NativeFeatures.starter && compactOffer.value?.key!=new.key && !FeatureDelivery.active(c) && choice.value.automatic(new.key) && !c.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered)
                try { Server(c).download(new) { if(FeatureDelivery.active(c))throw java.util.concurrent.CancellationException();percent.value = it } } catch (_: Exception) {}
        }
    }

    private fun ask(c: Context): Release? {
        val said = Server(c).latest()
        kept(c).edit().putString("release", said.toString()).putLong("checked", System.currentTimeMillis()).apply()
        compactOffer.value=compactFits(c,said)
        return fits(c, said).also {
            offer.value = it
            check.value = if (it == null) Check.Current else Check.Available
        }
    }

    /** Replacing the app ends everything it does, and a meeting or an annotation can't go on where it was. */
    private fun recording(c: Context) = MeetingStore(c).running() || AnnotateLink.live != null

    /** The person tapped Update. Android wants this app allowed to install once. */
    fun install(context: Context)=install(context,false)
    /** A starter may explicitly choose the ordinary full fallback. It must
     * not automatically replace the user’s split choice or silently install. */
    fun installFullFallback(context:Context){if(ly.anoma.hex.own.NativeFeatures.starter)install(context,true)}
    private fun install(context: Context,forceFull:Boolean) {
        if (phase.value == Phase.Loading) return
        val c = context.applicationContext
        if(FeatureDelivery.active(c))return
        fullFallbackWork=forceFull
        if (recording(c)) { why.value = c.getString(R.string.own_update_recording); phase.value = Phase.Failed; return }
        if (!allowed(c)) {
            phase.value = Phase.Asking
            try {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", c.packageName, null)))
            } catch (_: android.content.ActivityNotFoundException) { phase.value = Phase.Failed }
            return
        }
        percent.value = 0
        phase.value = Phase.Loading
        worker.execute { put(c,forceFull=forceFull) }
    }

    /** Installs the newest version. The server keeps only the last few, so it is asked again first. */
    private fun put(c: Context, hinted: Boolean = true, permitted: (() -> Boolean)? = null,forceFull:Boolean=false) {
        fun proceed() {
            if (permitted?.invoke() == false) throw java.util.concurrent.CancellationException()
        }
        if(ly.anoma.hex.own.NativeFeatures.starter&&!forceFull){
            // No whole monolithic download or silent version change for a
            // starter. Manual update replaces all currently installed splits.
            if(permitted!=null){ready();return}
            try{val release=ask(c)?:return ready();FeatureDelivery.update(c,release)}
            catch(e:Exception){featureFinished(false,e.message)}
            return
        }
        fun fullProceed(){
            proceed()
            if(FeatureDelivery.active(c))throw java.util.concurrent.CancellationException()
            if(forceFull&&!featureUpdateAllowed(c))throw IOException(c.getString(R.string.own_update_recording))
        }
        var pending = 0
        try {
            fullProceed()
            val server = Server(c)
            full = false
            try {
                val new = try { ask(c) ?: return ready() } catch (e: IOException) { offer.value?.takeIf(server::here) ?: throw e }
                fullProceed()
                server.download(new) { fullProceed(); percent.value = it }
            } catch (_: IOException) {
                // Nobody asked for the nightly one.
                if (permitted != null) return ready()
                if ((offer.value?.size ?: 0) > c.cacheDir.usableSpace) { full = true; why.value = c.getString(R.string.own_update_full); phase.value = Phase.Failed }
                else phase.value = Phase.Offline
                return
            }
            fullProceed()
            if (!hinted) server.hints.delete()
            phase.value = Phase.Installing
            val installer = c.packageManager.packageInstaller
            installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
            session = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(c.packageName)
                setSize(server.file.length())
                setInstallReason(PackageManager.INSTALL_REASON_USER)
                if(Build.VERSION.SDK_INT>=31)setRequireUserAction(if(forceFull)PackageInstaller.SessionParams.USER_ACTION_REQUIRED else PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            })
            scheduled = permitted != null
            pending = session
            installer.openSession(session).use { new ->
                fun put(from: File, name: String) =
                    new.openWrite(name, 0, from.length()).use { to -> from.inputStream().use { it.copyTo(to) }; new.fsync(to) }
                put(server.file, "h4x.apk")
                if (server.hints.exists()) put(server.hints, "h4x.dm")
                fullProceed()
                new.commit(PendingIntent.getBroadcast(c, 0, Intent(c, Installed::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE).intentSender)
                pending = 0
            }
        } catch (e: Exception) {
            if (pending != 0) {
                val id = pending
                session = 0
                runCatching { c.packageManager.packageInstaller.abandonSession(id) }
            }
            if (permitted == null) failed(c, e.message)
            else ready()
        }
    }

    /** Tries once more without the hints, in case they were the reason. */
    private fun failed(c: Context, reason: String?) {
        if (Server(c).hints.exists()) return worker.execute { put(c, hinted = false,forceFull=fullFallbackWork) }
        why.value = reason.orEmpty()
        phase.value = Phase.Failed
    }

    private fun ready() { phase.value = Phase.Ready }
    internal fun featurePromptOpen()=open||panel
    internal fun featureUpdateAllowed(c:Context)=!recording(c)&&!ly.anoma.hex.own.AnywhereLink.captureActive()
    internal fun componentActionAllowed(c:Context)=featureUpdateAllowed(c)&&phase.value in listOf(Phase.Ready,Phase.Offline,Phase.Failed)
    internal fun featureProgress(value:Int){percent.value=value;phase.value=Phase.Loading}
    internal fun featureInstalling(){phase.value=Phase.Installing}
    internal fun featureFinished(ok:Boolean,error:String?){if(ok||error==null)ready()else{why.value=error;phase.value=Phase.Failed}}

    /** At night. Android lets an app the person allowed to install replace itself without asking, however it came here first;
     * should it want to ask after all, the question waits until Hex is open. */
    fun quietly(context: Context, active: () -> Boolean, done: () -> Unit) {
        val c = context.applicationContext
        load(c)
        worker.execute {
            try {
                fun idle() = active() && automatic(c) && !c.getSystemService(android.os.PowerManager::class.java).isInteractive && !recording(c)
                fun available() = !FeatureDelivery.active(c)&&phase.value in listOf(Phase.Ready, Phase.Offline, Phase.Failed)
                if (!idle() || !available()) return@execute
                val new = ask(c)
                fun notSkipped() = offer.value?.let { choice.value.automatic(it.key) } == true
                if (new != null && notSkipped() && allowed(c) && idle() && available()) {
                    open = false
                    put(c, permitted = { idle() && allowed(c) && notSkipped() })
                }
            } catch (_: Exception) {} finally { done() }
        }
    }

    fun answered(c: Context, said: Intent) {
        if (said.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, 0) != session) return
        when (said.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION") val question = said.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (question != null && (open || panel) && !scheduled) c.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else ready()
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> ready()
            // The idle job has ended. A retry needs a new scheduled window.
            else -> if (scheduled) ready() else failed(c.applicationContext, said.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
        }
    }

    @androidx.compose.runtime.Composable fun HomeCard() = Unit
    @androidx.compose.runtime.Composable fun ComponentsCard() = FeatureComponentsCard()
    @androidx.compose.runtime.Composable fun SettingsCard() = UpdateSettings()
}

/** Android's answer to an installation. */
class Installed : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updates.answered(context, intent)
}

/** The nightly look for a new version. */
class Quietly : JobService() {
    @Volatile private var running: JobParameters? = null
    override fun onStartJob(params: JobParameters): Boolean {
        running = params
        Updates.quietly(this, { running === params }) {
            android.os.Handler(mainLooper).post {
                if (running === params) {
                    running = null
                    jobFinished(params, false)
                }
            }
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean {
        running = null
        return false
    }
}
