package ly.anoma.hex.own

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ly.anoma.hex.Card
import ly.anoma.hex.ChoiceRow
import ly.anoma.hex.Fold
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.speech.typingLayout
import ly.anoma.hex.typing.TypingPreferences

/** An asset-light first install lets the person explicitly select the same
 * real primary/secondary writing and dictation choices as Settings. No new
 * preference keys, no automatic whole-catalog download, no changing saved
 * defaults merely by opening this screen. */
@Composable internal fun LeanSetupChoices(){
    if(!LeanBootstrap.enabled){LeanTypingReadiness();return}
    val context=LocalContext.current
    val typing=remember{TypingPreferences(context)}
    val speech=remember{SpeechPreferences(context)}
    var revision by remember{mutableIntStateOf(0)}
    val primary=remember(revision){typing.layout}
    val spoken=remember(revision){speech.language}
    val actualSpeech=remember(revision){speech.spoken}
    val effective=remember(revision){typingLayout(typing.pinnedLayout,actualSpeech)?.layoutCode}
    val second=remember(revision){TwoLanguages.choice(context)}
    val automatic=stringResource(R.string.settings_automatic)
    fun name(language:String)=java.util.Locale.forLanguageTag(language).getDisplayLanguage(java.util.Locale.forLanguageTag(language))
    Fold(R.string.lean_setup_primary,primary?.label?:"$automatic · ${(actualSpeech.layout?:Spoken.English).label}"){
        Card{
            ChoiceRow(automatic,selected=primary==null,factory=true){typing.layout=null;revision++}
            Spoken.available(typing.arabicLayout,typing.koreanLayout).forEach{layout->
                Rule();ChoiceRow(layout.label,if(layout.hasModel)null else stringResource(R.string.layout_literal_no_model),selected=primary==layout){typing.layout=layout;revision++}
            }
        }
    }
    val actualSecond=remember(revision){if(effective==null)null else TwoLanguages.second(context,effective)}
    if(effective==null)ly.anoma.hex.Entry(stringResource(R.string.own_second),stringResource(R.string.no_prediction_layout),noteLines=Int.MAX_VALUE)
    else Fold(R.string.own_second,when(second){""->"$automatic · ${actualSecond?.let(::name)?:stringResource(R.string.own_second_none)}";"none"->stringResource(R.string.own_second_none);else->name(second)}){
        Card{
            ChoiceRow(automatic,selected=second.isEmpty(),factory=true){TwoLanguages.choose(context,"");revision++}
            Rule();ChoiceRow(stringResource(R.string.own_second_none),selected=second=="none"){TwoLanguages.choose(context,"none");revision++}
            TwoLanguages.all.filter{it!=effective}.forEach{language->Rule();ChoiceRow(name(language),selected=second==language){TwoLanguages.choose(context,language);revision++}}
        }
    }
    Fold(R.string.settings_dictation_language,spoken?.label?:"$automatic · ${actualSpeech.label}"){
        Card{
            ChoiceRow(automatic,selected=spoken==null,factory=true){speech.language=null;revision++}
            DictationLanguage.entries.forEach{language->Rule();ChoiceRow(language.label,selected=spoken==language){speech.language=language;revision++}}
        }
    }
    key(revision){LeanTypingReadiness()}
}
