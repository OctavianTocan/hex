package ly.anoma.hex.own

import android.content.Context

/** A future slim installer may explicitly prepare selected existing assets
 * on its worker, then check every current choice immediately before opening
 * Android's package installer. The current one-full-APK updater does not call
 * this yet. Nothing here changes preferences or contacts a server. */
internal object LeanBootstrap {
    val enabled get()=ly.anoma.hex.BuildConfig.OWN_LEAN_DATA
    fun readyForSlim(context:Context):Boolean=
        LeanTyping.readyForSlim(context)&&LeanSpeechAssets.readyForSlim(context)&&LeanVoiceData.readyForSlim(context)&&
            LeanCues.readyForSlim(context)&&PackagedFonts.readyForSlim(context)&&TonetteAssets.readyForBankless(context)
    fun prepareSelectedOffline(context:Context):Boolean=
        LeanTyping.prepareSelectedOffline(context)&&LeanSpeechAssets.prepareSelectedOffline(context)&&LeanVoiceData.prepareSelectedOffline(context)&&
            LeanCues.prepareSelectedOffline(context)&&PackagedFonts.prepareSelectedOffline(context)&&TonetteAssets.prepareAssignedOffline(context)&&readyForSlim(context)
}
