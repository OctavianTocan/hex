package ly.anoma.hex.own

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import ly.anoma.hex.keyboard.StripText
import ly.anoma.hex.keyboard.StripTypography
import kotlin.math.floor

import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import ly.anoma.hex.R
import ly.anoma.hex.inter
import ly.anoma.hex.keyboard.KeyboardMetrics
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.typing.TypingPreferences

internal enum class RailState(val title:Int){ Tools(R.string.preview_tools),Suggestions(R.string.preview_suggestions),Selecting(R.string.preview_selecting) }

/** Snapshot of the live row's actual preferences, including the settings that can be held for comparison. No editor or clipboard is read. */
internal data class RailSample(val editing:List<EditTool> = emptyList(),val editHeight:Int=100,val join:TopJoin=TopJoin.Line,
                              val tools:List<BarTool> = emptyList(),val toolRow:Boolean=true,val hexLeft:Boolean=false,
                              val toolsBetweenWords:Boolean=false,val privateTyping:Boolean=false,
                              val typography:StripTypography=StripTypography(),val equalSuggestions:Boolean=false,
                              val expandedSuggestions:Boolean=false){
    companion object{
        fun from(context:Context,typing:TypingPreferences,look:KeyLook)=RailSample(
            if(look.editing)EditTool.order(look).filter{it.second}.map{it.first}else emptyList(),look.editHeight,Moves.of(context).topJoin,
            BarTool.arranged(context).filter{it.second}.map{it.first}.filter{when(it){
                BarTool.Clipboard->typing.clipboardHistory
                // A synthetic ordinary editor has no real clipboard, correction to undo, or screen context.
                BarTool.Paste,BarTool.Undo,BarTool.Names->false
                BarTool.Rewrite->Language.able||PhoneWriter.ready(context)
                else->true
            }},typing.keyboardTools,typing.hexKeyLeft,typing.toolsBetweenWords,PrivateTyping.on(context),
            look.suggestionTypography,look.phoneEqualSlots,typing.expandedSuggestions)
    }
}
internal data class RailPicture(val top:Float,val strip:Float,val left:Float,val right:Float,val perchWidth:Float,val perchCenter:Float,
                                val micCenter:Float,val micFace:Float)

/** The live layout and the settings snapshot share the capacity and order of the toolbar, not a second fabricated list. */
internal object ToolbarSlots{
    fun fitting(tools:List<BarTool>,centerSpanDp:Float):List<BarTool>{
        val room=((centerSpanDp/44f).toInt()-1).coerceAtLeast(1);val steady=tools-BarTool.Undo
        return if(BarTool.Undo in tools)steady.take(room-1)+BarTool.Undo else steady.take(room)
    }
}

@Composable internal fun railPainters(look:KeyLook,rails:RailSample,icons:Icons,phone:Boolean):Map<Int,Painter>{
    val resources=(rails.editing.map{it.icon}+rails.tools.map{it.icon}+
        listOf(R.drawable.ic_tools,R.drawable.ic_own_show_tools,R.drawable.ic_own_show_words,R.drawable.ic_own_private,R.drawable.ic_own_dictate,R.drawable.hex_mark,R.drawable.ic_own_down)).distinct()
    return resources.associateWith{id->painterResource(if(id==R.drawable.hex_mark)id else look.icon(id,icons,phone))}
}

/** Same configured rows and palette in every appearance preview, in the synthetic editor’s effective state. The companion gets a
 * reserved strip cell exactly as the live toolbar does; the parent paints the actor there, never over a tool. */
internal fun DrawScope.previewRails(rails:RailSample,state:RailState,colours:Palette,painters:Map<Int,Painter>,measurer:TextMeasurer,
                                    unitsPerDp:Float,editHigh:Float,stripHigh:Float,google:Boolean,gboard:Boolean,phoneIcons:Boolean,
                                    landscape:Boolean,hasBuddy:Boolean,language:Spoken,hint:String,buddyMic:Boolean=false,
                                    sampleWords:List<String>?=null,sideFont:Typeface,centerFont:Typeface,wordsPreview:SuggestionWordsPreview,knob:KnobColors?=null):RailPicture{
    val width=size.width;val ink=Color(colours.ink);val accent=Color(colours.accent);val key=Color(colours.key)
    val dp=unitsPerDp;val side=KeyboardMetrics.SIDE*dp;val left=side;val right=width-side
    val glyph=if(landscape)18*dp else 21*dp
    if(editHigh>0&&rails.editing.isNotEmpty()){
        val fill=rails.join.fill(colours.keyboard,colours.ink)
        if(fill!=android.graphics.Color.TRANSPARENT)drawRect(Color(fill),Offset.Zero,Size(width,editHigh))
        val editSide=2*dp;val cell=(width-2*editSide)/rails.editing.size
        rails.editing.forEachIndexed{i,tool->
            val x=editSide+i*cell;val chosen=state==RailState.Selecting&&tool==EditTool.Select
            val enabled=state==RailState.Selecting||(tool!=EditTool.Copy&&tool!=EditTool.Lookup)
            if(chosen)drawRoundRect(accent,Offset(x+dp*2,dp*3),Size((cell-4*dp).coerceAtLeast(1f),(editHigh-6*dp).coerceAtLeast(1f)),CornerRadius(10*dp))
            painters[tool.icon]?.let{icon(it,Offset(x,0f) to Size(cell,editHigh),minOf(glyph,cell-4*dp,editHigh-8*dp).coerceAtLeast(1f),
                if(chosen)Color(colours.accentInk)else ink.copy(alpha=if(enabled)1f else .38f))}
        }
        if(rails.join==TopJoin.Line)drawLine(Color(TopJoin.line(colours.ink)),Offset(0f,editHigh-dp/2),Offset(width,editHigh-dp/2),dp.coerceAtLeast(1f))
    }
    val micWidth=minOf((if(google||buddyMic)54f else maxOf(46f,KeyboardMetrics.HEX_KEY))*dp,(right-left)*.18f)
    val menuWidth=minOf((if(rails.toolRow){if(google)54f else 44f}else 62f)*dp,(right-left)*.18f)
    val micAt=if(rails.hexLeft)left else right-micWidth
    val menuAt=if(rails.hexLeft)right-menuWidth else left
    if(knob!=null)drawIntoCanvas{canvas->
        val start=if(rails.hexLeft)left+micWidth else left
        val end=if(rails.hexLeft)right else right-micWidth
        KnobPainter().display(canvas.nativeCanvas,KnobBox(start,editHigh,end,editHigh+stripHigh),knob,dp)
    }
    val freeStart=if(rails.hexLeft)left+micWidth else left+menuWidth
    val freeEnd=if(rails.hexLeft)right-menuWidth else right-micWidth
    val showSuggestions=state==RailState.Suggestions
    // Same optional reserved arrow width as the running ordinary suggestion row.
    val expandedWidth=if(showSuggestions&&rails.expandedSuggestions&&!rails.privateTyping&&language.hasModel)
        minOf(StripText.EXPANDED_WIDTH*dp,(freeEnd-freeStart).coerceAtLeast(0f))else 0f
    val perchRoom=(freeEnd-freeStart-expandedWidth-135f*dp).coerceAtLeast(0f)
    val perchWidth=if(hasBuddy&&perchRoom>=28f*dp)minOf((if(landscape)36f else 44f)*dp,perchRoom)else 0f
    val perchCenter=freeEnd-perchWidth*.5f
    val contentEnd=(freeEnd-perchWidth-expandedWidth).coerceAtLeast(freeStart)
    // The sample uses the same icons and slots as a real ordinary editor. Only the text and selection are synthetic.
    val face=minOf(VoiceFace.FACE*dp,micWidth,stripHigh*.88f)*(if(buddyMic&&landscape).82f else 1f)
    val micCenter=if(buddyMic){
        (if(rails.hexLeft)VoiceFace.EDGE*dp else width-VoiceFace.EDGE*dp).coerceIn(micAt+face*.5f,micAt+micWidth-face*.5f)
    }else micAt+micWidth*.5f
    fun buttonFace(x:Float,w:Float,center:Float=x+w*.5f){
        val x0=center-face/2;val y0=editHigh+(stripHigh-face)/2
        if(google)translate(x0,y0){drawPath(VoiceShape.Scallop.path(face).asComposePath(),Color(colours.modifier))}
        else if(gboard)drawCircle(key,face/2,Offset(center,editHigh+stripHigh/2))
    }
    buttonFace(micAt,micWidth,micCenter)
    val mark=if(phoneIcons||google)R.drawable.ic_own_dictate else R.drawable.hex_mark
    if(!buddyMic)painters[mark]?.let{icon(it,Offset(micAt,editHigh) to Size(micWidth,stripHigh),glyph.coerceAtMost(face*.83f),ink)}
    if(rails.toolRow){
        if(google)buttonFace(menuAt,menuWidth)
        val symbol=when {
            rails.privateTyping -> R.drawable.ic_own_private
            showSuggestions && rails.toolsBetweenWords -> R.drawable.ic_own_show_tools
            else -> R.drawable.ic_tools
        }
        painters[symbol]?.let{icon(it,Offset(menuAt,editHigh) to Size(menuWidth,stripHigh),glyph.coerceAtMost(menuWidth*.75f),ink)}
    }else write(measurer,if(showSuggestions)"⋯"else "Hex",Offset(menuAt,editHigh) to Size(menuWidth,stripHigh),
        TextStyle(color=ink,fontFamily=inter,fontWeight=FontWeight.Medium,fontSize=(13f*dp).toSp()))
    val available=(contentEnd-freeStart).coerceAtLeast(1f)
    if(showSuggestions){
        val words=sampleWords?:BuddyPreviewSample.words(language)
        drawSuggestionWords(words,Offset(freeStart,editHigh),Size(available,stripHigh),dp,rails.typography,
            rails.equalSuggestions,sideFont,centerFont,ink,Color(colours.rule),wordsPreview)
        if(expandedWidth>0f)painters[R.drawable.ic_own_down]?.let{
            icon(it,Offset(contentEnd,editHigh) to Size(expandedWidth,stripHigh),minOf(glyph,expandedWidth*.65f),ink)
        }
    }else{
        val shown=ToolbarSlots.fitting(if(rails.toolRow)rails.tools else emptyList(),(available+(micWidth+menuWidth)*.5f)/dp.coerceAtLeast(.01f))
        if(shown.isEmpty())write(measurer,hint,Offset(freeStart,editHigh) to Size(available,stripHigh),TextStyle(color=Color(colours.quiet),fontFamily=inter,fontSize=(13*dp).toSp()))
        else shown.forEachIndexed{i,tool->
            val cell=available/shown.size;val x=freeStart+i*cell
            painters[tool.icon]?.let{icon(it,Offset(x,editHigh) to Size(cell,stripHigh),minOf(glyph,cell*.8f),ink)}
        }
    }
    return RailPicture(editHigh,stripHigh,left,right,perchWidth,perchCenter,micCenter,face)
}

/** Cache only the three synthetic labels' native layouts. Animated key
 * previews do not repeat font shaping every frame. Each preview has its own
 * instance and replaces its single snapshot on a changed word, style or size. */
internal class SuggestionWordsPreview {
    internal data class Key(val text:List<String>,val width:Float,val height:Float,val dp:Float,val typography:StripTypography,
                            val equal:Boolean,val side:Typeface,val center:Typeface,val ink:Int)
    internal data class Cell(val x:Float,val width:Float,val layout:StaticLayout?)
    internal data class Frame(val cells:List<Cell>,val separators:List<Float>,val divider:Float,val labelHeight:Float,val padding:Float)
    private var key:Key?=null
    private var frame:Frame?=null
    internal fun layout(input:Key):Frame{
        if(key==input)frame?.let{return it}
        val (text,width,height,dp,typography,equal,sideFont,centerFont,ink)=input
        val paints=List(3){i->TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{
            typeface=if(i==1)centerFont else sideFont;color=ink
            textSize=typography.nominal*dp;textScaleX=1f;fontFeatureSettings="tnum"
        }}
        val filled=text.map{it.isNotEmpty()}
        val padding=typography.spacing*dp
        val natural=text.mapIndexed{i,w->if(w.isEmpty())0f else paints[i].measureText(w)+2*padding}
        val weights=StripText.weights(width,natural,filled,equal,56f*dp)
        val total=weights.sum()
        val divider=StripText.dividerPixels(dp).toFloat()
        val separators=(1..2).count{filled[it-1]&&filled[it]}
        val room=(width-separators*divider).coerceAtLeast(0f)
        val high=typography.labelHeight(height/dp)*dp
        val cells=ArrayList<Cell>(3);val marks=ArrayList<Float>(2)
        var x=0f
        if(total>0f)for(i in 0..2){
            if(i>0&&filled[i-1]&&filled[i]){marks.add(x+divider*.5f);x+=divider}
            val span=room*weights[i]/total
            val paint=paints[i];val word=text[i]
            val available=floor(span-2*padding).toInt()
            val layout=if(available>0&&word.isNotEmpty()){
                val fitted=typography.fit(available.toFloat(),high,{s->paint.textSize=s*dp;paint.measureText(word)},
                    {s->paint.textSize=s*dp;val m=paint.fontMetrics;m.descent-m.ascent})
                paint.textSize=fitted.size*dp;paint.textScaleX=fitted.scaleX
                StaticLayout.Builder.obtain(word,0,word.length,paint,available)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                    .setMaxLines(1).setEllipsize(TextUtils.TruncateAt.END).setEllipsizedWidth(available).build()
            }else null
            // KeyboardView explicitly keeps its key/strip layout LTR even
            // in an RTL locale. Text itself still uses its natural bidi run.
            cells.add(Cell(x,span,layout))
            x+=span
        }
        val out=Frame(cells,marks,divider,high,padding)
        key=input;frame=out;return out
    }
}

/** The appearance rail and the live typography setting sample use the same
 * slot weights, text-size/narrowing policy, selected actual Android typefaces,
 * and native one-line ellipsis as SuggestionLayout. No editor text is read.
 * Coordinates are scaled to the sample's actual logical dp. */
internal fun DrawScope.drawSuggestionWords(words:List<String>,at:Offset,box:Size,dp:Float,typography:StripTypography,
                                          equal:Boolean,sideFont:Typeface,centerFont:Typeface,ink:Color,rule:Color,
                                          preview:SuggestionWordsPreview){
    if(box.width<=0f||box.height<=0f||dp<=0f)return
    val frame=preview.layout(SuggestionWordsPreview.Key(List(3){words.getOrNull(it).orEmpty()},box.width,box.height,dp,typography,equal,
        sideFont,centerFont,ink.toArgb()))
    val lineHeight=minOf(box.height,20f*dp)
    for(x in frame.separators)drawLine(rule,Offset(at.x+x,at.y+(box.height-lineHeight)/2),Offset(at.x+x,at.y+(box.height+lineHeight)/2),frame.divider)
    for(cell in frame.cells)cell.layout?.let{layout->
        val x=at.x+cell.x
        drawIntoCanvas{canvas->
            val native=canvas.nativeCanvas;val save=native.save()
            native.clipRect(x,at.y+(box.height-frame.labelHeight)/2,x+cell.width,at.y+(box.height+frame.labelHeight)/2)
            native.translate(x+frame.padding,at.y+(box.height-layout.height)/2)
            layout.draw(native);native.restoreToCount(save)
        }
    }
}
