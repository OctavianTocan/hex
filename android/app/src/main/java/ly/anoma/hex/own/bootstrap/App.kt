package ly.anoma.hex.own

import android.app.Application

/** What this build adds to Hex as soon as the app or its keyboard starts. */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        NativeFeatures.attach(this)
        // The language models' own process has nothing to show and starts afresh each time (Thinker.kt).
        if (getProcessName() != packageName) return
        Crashes.start(this)
        // Before anything reads a setting.
        Crashes.guard("settings-file", Unit) { SettingsFile.recover(this) }
        KeyboardStats.attach(noBackupFilesDir)
        TypingStats.attach(this)
        AnnotateRecovery.start(this)
        AnnotateShare.resume(this)
        MeetingLink.start(this)
        KeyLook(this).retireTools()
        TonetteAssets.start(this)
        BarTool.bringMeeting(this)
        OneModel.start(this)
        // Older versions could enable the recognizer solely for Android's assistant role.
        val old = getSharedPreferences("own-assistant", MODE_PRIVATE)
        if (old.getBoolean("enabledRecognizer", false)) Crashes.guard("recognizer", Unit) {
            ly.anoma.hex.SpeechRecognizerLab.setEnabled(this, false)
            old.edit().remove("enabledRecognizer").apply()
        }
        if (PhoneWriter.preferred(this) || Moves.of(this).phraseModel == 2) PhoneWriter.check()
        try { Themes.start(this) } catch (why: Exception) { Crashes.note("theme", why) }
    }
}
