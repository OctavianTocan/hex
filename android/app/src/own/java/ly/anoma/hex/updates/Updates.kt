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
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.io.IOException
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import ly.anoma.hex.MainActivity
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.StripNotice

/** New versions of our own Hex, from our own server. Android only takes one that carries this version's signature.
 * The app asks to be updated before anything else; the keyboard goes on working, and says so once. Left alone, the
 * phone updates it at night: replacing the app closes an open keyboard, so never while someone may be typing. */
internal object Updates {
    enum class Phase { Ready, Asking, Loading, Installing, Offline, Failed }
    /** What is known about our version: [Unknown] is a check that didn't reach the server. */
    enum class Check { None, Running, Current, Unknown }

    val offer = MutableStateFlow<Release?>(null)
    val phase = MutableStateFlow(Phase.Ready)
    val check = MutableStateFlow(Check.None)
    val percent = MutableStateFlow(0)
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "Hex updates") }
    private const val MINUTE = 60_000L
    private const val JOB = 7101
    private var loaded = false
    /** The keyboard's field now, unless it is a password field. */
    private var keyboard: ((StripNotice?) -> Unit)? = null
    @Volatile private var session = 0
    /** Android's question for the first installation shows only over an open app. */
    @Volatile private var open = false

    private fun kept(c: Context) = c.getSharedPreferences("own-updates", Context.MODE_PRIVATE)
    fun installed(c: Context) = c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode
    fun automatic(c: Context) = kept(c).getBoolean("automatic", true)
    fun setAutomatic(c: Context, on: Boolean) { kept(c).edit().putBoolean("automatic", on).apply(); plan(c) }
    fun allowed(c: Context) = c.packageManager.canRequestPackageInstalls()
    private fun fits(c: Context, r: Release) = r.takeIf { it.code > installed(c) && it.minSdk <= Build.VERSION.SDK_INT }

    /** What the server said last, so a newer version is known from the first moment and without a connection. */
    @Synchronized private fun load(c: Context) {
        if (loaded) return
        loaded = true
        offer.value = runCatching { Release(org.json.JSONObject(kept(c).getString("release", null)!!)) }.getOrNull()?.let { fits(c, it) }
        if (offer.value == null) Server(c).file.delete()
        plan(c)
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
        if (phase.value == Phase.Asking && allowed(c)) install(c) else if (due(c, 10)) look(c)
    }

    fun keyboardShown(context: Context, secure: Boolean, show: (StripNotice?) -> Unit) {
        if (secure) { keyboard = null; show(null); return }
        val c = context.applicationContext
        load(c)
        keyboard = show
        show(notice(c))
        if (due(c, 6 * 60)) look(c)
    }

    private fun notice(c: Context): StripNotice? {
        val r = offer.value ?: return null
        if (kept(c).getLong("hidden", 0) >= r.code) return null
        val hide = { kept(c).edit().putLong("hidden", r.code).apply() }
        return StripNotice(c.getString(R.string.own_update_strip), c.getString(R.string.own_update_hide), tap = {
            hide()
            c.startActivity(Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        }, dismiss = hide)
    }

    fun look(context: Context) {
        val c = context.applicationContext
        check.value = Check.Running
        worker.execute {
            try { ask(c) } catch (_: IOException) { check.value = Check.Unknown }
            c.mainExecutor.execute { keyboard?.invoke(notice(c)) }
        }
    }

    private fun ask(c: Context): Release? {
        val said = Server(c).latest()
        kept(c).edit().putString("release", said.toString()).putLong("checked", System.currentTimeMillis()).apply()
        check.value = Check.Current
        return fits(c, said).also { offer.value = it }
    }

    /** The person tapped Update. Android wants this app allowed to install once. */
    fun install(context: Context) {
        val c = context.applicationContext
        if (!allowed(c)) {
            phase.value = Phase.Asking
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", c.packageName, null)))
            return
        }
        percent.value = 0
        phase.value = Phase.Loading
        worker.execute { put(c, offer.value) }
    }

    private fun put(c: Context, release: Release?) {
        try {
            val server = Server(c)
            try { server.download(release ?: ask(c) ?: return ready()) { percent.value = it } }
            catch (_: IOException) { phase.value = Phase.Offline; return }
            phase.value = Phase.Installing
            val installer = c.packageManager.packageInstaller
            installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
            session = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(c.packageName)
                setSize(server.file.length())
                setInstallReason(PackageManager.INSTALL_REASON_USER)
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            })
            installer.openSession(session).use { new ->
                new.openWrite("hex.apk", 0, server.file.length()).use { to -> server.file.inputStream().use { it.copyTo(to) }; new.fsync(to) }
                new.commit(PendingIntent.getBroadcast(c, 0, Intent(c, Installed::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE).intentSender)
            }
        } catch (_: Exception) { phase.value = Phase.Failed }
    }

    private fun ready() { phase.value = Phase.Ready }

    /** At night: only once Android lets this app replace itself without asking, which it does after the first time. */
    fun quietly(context: Context, done: () -> Unit) {
        val c = context.applicationContext
        worker.execute {
            try {
                val from = c.packageManager.getInstallSourceInfo(c.packageName).installingPackageName
                val new = ask(c)
                if (new != null && from == c.packageName && allowed(c)) { open = false; put(c, new) }
            } catch (_: Exception) {} finally { done() }
        }
    }

    fun answered(c: Context, said: Intent) {
        if (said.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, 0) != session) return
        when (said.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION") val question = said.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (question != null && open) c.startActivity(question.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else ready()
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> ready()
            else -> phase.value = Phase.Failed
        }
    }

    @androidx.compose.runtime.Composable fun HomeCard() = UpdatePage()
    @androidx.compose.runtime.Composable fun SettingsCard() = UpdateSettings()
}

/** Android's answer to an installation. */
class Installed : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Updates.answered(context, intent)
}

/** The nightly look for a new version. */
class Quietly : JobService() {
    override fun onStartJob(params: JobParameters): Boolean { Updates.quietly(this) { jobFinished(params, false) }; return true }
    override fun onStopJob(params: JobParameters) = false
}
