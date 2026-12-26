package ly.anoma.hex.own

import android.app.Application

/** What this build adds to Hex as soon as the app or its keyboard starts. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // The language models' own process has nothing to show and starts afresh each time (Thinker.kt).
        if (getProcessName() != packageName) return
        Crashes.start(this)
        try { Themes.start(this) } catch (why: Exception) { Crashes.note("theme", why) }
    }
}
