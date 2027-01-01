package ly.anoma.hex.own

import android.content.Context
import java.io.IOException
import ly.anoma.hex.R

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

    /** The bridge explicitly preserves all data which is bundled on THIS full
     * installation, not merely the currently selected language or sound.
     * Android keeps existing private downloaded models/fonts/effects and all
     * preferences by package identity. Never download or reset them here. */
    internal data class Preservation(val groups:Set<String>,val speech:List<LeanSpeechAssets.Asset>,
                                     val fonts:Set<Pair<String,String>>,val bank:Boolean){
        val steps get()=groups.size+speech.size+fonts.size+(if(bank)1 else 0)
    }
    private fun snapshot(context:Context)=Preservation(LeanData.bundledKeys(context),LeanSpeechAssets.bundledAssets(context),
        PackagedFonts.bundledKeys(context),TonetteAssets.bundledForMigration(context))
    fun prepareAvailableOffline(context:Context,packageSpace:Long,wanted:()->Boolean,progress:(Int)->Unit):Preservation {
        fun proceed(){if(!wanted())throw IOException(context.getString(R.string.feature_migration_cancelled))}
        proceed();val plan=snapshot(context)
        // Temporary copies and the OS installer need extra room until the old
        // package is replaced. Existing independently verified files cost 0.
        val required=plan.groups.sumOf{LeanData.missingRetentionBytes(context,it)}+
            LeanSpeechAssets.missingRetentionBytes(context,plan.speech)+PackagedFonts.missingRetentionBytes(context,plan.fonts)+
            (if(plan.bank)TonetteAssets.missingBankRetentionBytes(context)else 0L)+packageSpace
        proceed()
        if(context.noBackupFilesDir.usableSpace<required+16_000_000L)throw IOException(context.getString(R.string.feature_migration_space))
        var complete=0
        fun accepted(){progress(if(plan.steps==0)100 else (++complete*100/plan.steps).coerceIn(0,100))}
        fun kept(ok:Boolean){if(!ok){proceed();throw IOException(context.getString(R.string.feature_migration_preserve_failed))}}
        for(key in plan.groups.sorted()){proceed();kept(LeanData.retain(context,key,wanted));accepted()}
        kept(LeanSpeechAssets.prepareBundledOffline(context,plan.speech,wanted,::accepted))
        kept(PackagedFonts.prepareBundledOffline(context,plan.fonts,wanted,::accepted))
        if(plan.bank){kept(TonetteAssets.prepareWholeBankOffline(context,wanted));accepted()}
        proceed();progress(100);return plan
    }
    /** Final pre-commit verification, once on the worker, never on a typing
     * callback or for each package-download chunk. The original bundle
     * remains usable on a failure; successful partial copies are reusable. */
    fun preserved(context:Context,plan:Preservation,wanted:()->Boolean):Boolean=runCatching{
        wanted()&&snapshot(context)==plan&&plan.groups.all{wanted()&&LeanData.retained(context,it)}&&
            LeanSpeechAssets.retained(context,plan.speech)&&wanted()&&PackagedFonts.retained(context,plan.fonts)&&
            (!plan.bank||TonetteAssets.retainedBank(context))&&wanted()&&snapshot(context)==plan
    }.getOrDefault(false)

}
