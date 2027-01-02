package ly.anoma.hex.own

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ly.anoma.hex.Available
import ly.anoma.hex.Card
import ly.anoma.hex.Label
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.keyboard.KeyboardMetrics
import ly.anoma.hex.keyboard.StripFit
import ly.anoma.hex.keyboard.StripText
import ly.anoma.hex.keyboard.StripTypography
import ly.anoma.hex.typing.TypingPreferences

/** A real bounded strip sample, not a second font/fit implementation. Changes
 * are visible while dragging, with the selected values saved when released. */
@Composable
internal fun SuggestionTypographySettings(typing:TypingPreferences,revision:Int){
    val context=LocalContext.current
    val look=remember{KeyLook(context)}
    var size by remember(revision){mutableIntStateOf(look.suggestionSize)}
    var padding by remember(revision){mutableIntStateOf(look.suggestionPadding)}
    var fit by remember(revision){mutableStateOf(look.suggestionFit)}
    var smallest by remember(revision){mutableIntStateOf(look.suggestionSmallest)}
    var narrowest by remember(revision){mutableIntStateOf(look.suggestionNarrowest)}
    val style=StripTypography(size,padding,fit,smallest,narrowest)
    val preview=remember{SuggestionWordsPreview()}
    val font=look.font;val weight=look.weight
    val fontRevision=if(font.download!=null)FontAvailability.revision.collectAsState().value else 0
    val side=remember(font,weight,fontRevision){font.typeface(context,font.nearest(450+weight-KeyLook.REGULAR))}
    val center=remember(font,weight,fontRevision){font.typeface(context,font.nearest(700+weight-KeyLook.REGULAR))}
    val knob=look.knobPalette.colors
    val knobPainter=remember{KnobPainter()}
    val ink=Color(PhoneLook.keyboardColor(context,R.color.ink));val rule=Color(PhoneLook.keyboardColor(context,R.color.rule))
    val language=sampleLanguage(context,typing)
    val examples=when(language.layoutCode){
        "en"->listOf("a","keyboard","extraordinarily")
        "es"->listOf("a","teclado","extraordinariamente")
        else->BuddyPreviewSample.words(language)
    }
    val description=stringResource(R.string.strip_typography_preview,examples.joinToString(", "))
    val stripHeight=if(context.resources.configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE)
        KeyboardMetrics.STRIP_LANDSCAPE else KeyboardMetrics.STRIP
    Heading(R.string.strip_typography)
    Card{
        Label(stringResource(R.string.strip_typography_note),size=13,muted=true,lines=Int.MAX_VALUE,
            mod=Modifier.padding(horizontal=16.dp,vertical=8.dp))
        Canvas(Modifier.fillMaxWidth().padding(horizontal=14.dp).height(stripHeight.dp).semantics{contentDescription=description}){
            if(knob!=null)drawIntoCanvas{knobPainter.display(it.nativeCanvas,KnobBox(0f,0f,this.size.width,this.size.height),knob,density)}
            drawSuggestionWords(examples,Offset.Zero,this.size,density,style,look.phoneEqualSlots,side,center,ink,rule,preview)
        }
        Rule()
        Percent(R.string.strip_text_size,size,StripText.SIZES,{size=it},default=StripText.DEFAULT_SIZE){look.suggestionSize=size}
        Rule()
        Percent(R.string.strip_text_spacing,padding,StripText.GAPS,{padding=it},unit=R.string.slide_delete_step_dp,default=StripText.PADDING){look.suggestionPadding=padding}
        Rule()
        Label(stringResource(R.string.strip_long_words),size=16,mod=Modifier.padding(horizontal=16.dp,vertical=8.dp))
        Choice(StripFit.entries.map{it.title},fit.ordinal,default=StripFit.Shrink.ordinal){which->
            fit=StripFit.entries[which];look.suggestionFit=fit
        }
        Rule()
        Available(fit.shrink,stringResource(R.string.strip_shrink_required)){
            Percent(R.string.strip_smallest_text,smallest,StripText.SMALLEST,{smallest=it},default=StripText.DEFAULT_SMALLEST){look.suggestionSmallest=smallest}
        }
        Rule()
        Available(fit.narrow,stringResource(R.string.strip_narrow_required)){
            Percent(R.string.strip_narrowest_letters,narrowest,StripText.NARROWEST,{narrowest=it},default=StripText.DEFAULT_NARROWEST){look.suggestionNarrowest=narrowest}
        }
    }
}
