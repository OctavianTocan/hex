package ly.anoma.hex.own

import android.app.Application

/** What this build adds to Hex as soon as the app or its keyboard starts. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Crashes.start(this)
        Themes.start(this)
    }
}
