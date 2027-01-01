package ly.anoma.hex.own

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ly.anoma.hex.Card
import ly.anoma.hex.Entry
import ly.anoma.hex.Page
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.speech.SpeechPreferences

/** An old full install can sideload the lean build without retaining every
 * bundled byte. Show only actually missing selected things, with existing
 * recovery routes. No reset, mandatory wizard, network or preference change. */
@Composable internal fun LeanRecoveryCard(speech:SpeechPreferences,revision:Int,open:(Page)->Unit,fonts:()->Unit){
    if(!LeanBootstrap.enabled)return
    val context=LocalContext.current
    val route=speechRoute(speech)
    val chosen=LeanTyping.selectedGroups(context)
    val needsComponents=NativeFeatures.requiredSpeech(context,speech.options(null)).any{!NativeFeatures.has(context,it)}
    val result by produceState<List<Page>?>(null,context,revision,chosen){
        value=withContext(Dispatchers.IO){buildList{
            if(LeanTyping.missing(context).isNotEmpty())add(Page.Writing)
            if(Voices.all(context).flatMap{it.languages}.distinct().any{language->Voices.choice(context,language)!=null&&Voices.picked(context,language)==null})add(Page.VoiceModels)
            val font=KeyLook(context).font
            if(!PackagedFonts.available(context,font)||
                font.smart==null&&SmartFont.earlier(context)?.let{PackagedFonts.missingLegacySmartBytes(context,it)>0L}==true)add(Page.Appearance)
            if(speech.dictationSounds&&!LeanCues.available(context,speech.soundSet))add(Page.Sounds)
            if(!TonetteAssets.readyForBankless(context))add(Page.SoundPacks)
        }}
    }
    val voiceComponent=Page.VoiceModels in result.orEmpty()&&!NativeFeatures.has(context,NativeFeature.Voice)
    val pages=buildList{if(route.reason!=null)add(Page.Model);if(needsComponents||voiceComponent)add(Page.Updates);addAll(result.orEmpty())}.distinct()
    if(pages.isEmpty())return
    Card{
        Entry(stringResource(R.string.lean_recovery_title),stringResource(R.string.lean_recovery_note),noteLines=Int.MAX_VALUE)
        pages.forEach{page->
            Rule()
            val title=when(page){Page.Appearance->R.string.own_font;Page.Updates->R.string.feature_components;else->page.title}
            Entry(stringResource(title),if(page==Page.Model)route.reason else null,action={if(page==Page.Appearance)fonts()else open(page)})
        }
    }
}
