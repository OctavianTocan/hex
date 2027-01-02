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
                              val toolsBetweenWords:Boolean=false,val privateTyping:Boolean=false){
    companion object{
        fun from(context:Context,typing:TypingPreferences,look:KeyLook)=RailSample(
            if(look.editing)EditTool.order(look).filter{it.second}.map{it.first}else emptyList(),look.editHeight,Moves.of(context).topJoin,
            BarTool.arranged(context).filter{it.second}.map{it.first}.filter{when(it){
                BarTool.Clipboard->typing.clipboardHistory
                // A synthetic ordinary editor has no real clipboard, correction to undo, or screen context.
                BarTool.Paste,BarTool.Undo,BarTool.Names->false
                BarTool.Rewrite->Language.able||PhoneWriter.ready(context)
                else->true
            }},typing.keyboardTools,typing.hexKeyLeft,typing.toolsBetweenWords,PrivateTyping.on(context))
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
        listOf(R.drawable.ic_tools,R.drawable.ic_own_show_tools,R.drawable.ic_own_show_words,R.drawable.ic_own_private,R.drawable.ic_own_dictate,R.drawable.hex_mark)).distinct()
    return resources.associateWith{id->painterResource(if(id==R.drawable.hex_mark)id else look.icon(id,icons,phone))}
}

/** Same configured rows and palette in every appearance preview, in the synthetic editor’s effective state. The companion gets a
 * reserved strip cell exactly as the live toolbar does; the parent paints the actor there, never over a tool. */
internal fun DrawScope.previewRails(rails:RailSample,state:RailState,colours:Palette,painters:Map<Int,Painter>,measurer:TextMeasurer,
                                    unitsPerDp:Float,editHigh:Float,stripHigh:Float,google:Boolean,gboard:Boolean,phoneIcons:Boolean,
                                    landscape:Boolean,hasBuddy:Boolean,language:Spoken,hint:String,buddyMic:Boolean=false,
                                    sampleWords:List<String>?=null):RailPicture{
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
    val freeStart=if(rails.hexLeft)left+micWidth else left+menuWidth
    val freeEnd=if(rails.hexLeft)right-menuWidth else right-micWidth
    val perchRoom=(freeEnd-freeStart-135f*dp).coerceAtLeast(0f)
    val perchWidth=if(hasBuddy&&perchRoom>=28f*dp)minOf((if(landscape)36f else 44f)*dp,perchRoom)else 0f
    val perchCenter=freeEnd-perchWidth*.5f
    val contentEnd=(freeEnd-perchWidth).coerceAtLeast(freeStart)
    val showSuggestions=state==RailState.Suggestions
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
        val words=sampleWords ?: BuddyPreviewSample.words(language);val cell=available/3
        for((i,word) in words.withIndex()){
            write(measurer,word,Offset(freeStart+cell*i,editHigh) to Size(cell,stripHigh),TextStyle(color=ink,fontFamily=inter,fontWeight=FontWeight.Medium,fontSize=(14f*dp).toSp()))
            if(i>0)drawLine(Color(colours.rule),Offset(freeStart+cell*i,editHigh+stripHigh*.25f),Offset(freeStart+cell*i,editHigh+stripHigh*.75f),dp.coerceAtLeast(1f))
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
