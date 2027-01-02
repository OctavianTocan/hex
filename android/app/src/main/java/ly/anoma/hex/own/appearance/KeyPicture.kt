package ly.anoma.hex.own

import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.clipRect

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.EnterKey
import ly.anoma.hex.keyboard.HoneyGrid
import ly.anoma.hex.keyboard.KeyboardMetrics
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.Spoken

/** The keyboard with the chosen colours and shapes, drawn small. */
@Composable
internal fun KeyPicture(look: KeyLook, chosenSample: KeySample, sideKey: SideKey, voice: VoiceKey, numberRow: Boolean, hand: Hand,
                        typing: ly.anoma.hex.typing.TypingPreferences, pressed: Char?, replay:Int, edit: (LookPart) -> Unit, showCompanionRail: Boolean = false, editor:PreviewEditor = PreviewEditor()) {
    val phone = chosenSample.phone
    val knob=chosenSample.knob.colors
    val uniformSample = if (phone.uniform) chosenSample.copy(borders=true,round=false,
        corners=if(phone.customFinish)chosenSample.corners else 50,
        depth=if(phone.customFinish)chosenSample.depth else Depth.Flat,
        icons=Icons.Hex,silhouette=Silhouette.Classic,detail=50,
        intensity=if(phone.customFinish)chosenSample.intensity else 0) else chosenSample
    val sample=if(knob!=null)uniformSample.copy(borders=true,round=false,corners=50,depth=Depth.Flat,silhouette=Silhouette.Classic,detail=50,intensity=0)else uniformSample
    val (ground, veil, borders, round, keyFont, letters, corners, depth, icons, silhouette) = sample
    val amount = .3f + sample.intensity * .014f
    fun symbol(drawable: Int) = look.icon(drawable, icons, phone.icons)
    val context = LocalContext.current
    val shade = Themes.shade(context)
    val dark = shade == Shade.Dark || shade == Shade.Automatic && isSystemInDarkTheme()
    val chosen = Themes.chosen(context)
    val theme = Themes.all(context).firstOrNull { it.id == chosen } ?: return
    val colours = knob?.rail ?: phone.palette.colors(dark) ?: if (dark) theme.night else theme.day
    val layout = typing.pinnedLayout ?: SpeechPreferences(context).spoken.layout ?: Spoken.English
    val page = ly.anoma.hex.keyboard.KeyboardPage(layout, false, false, editor.shifted(typing,layout), false, EnterKey.from(null),
        numberRow = numberRow, swiftKey = typing.swiftKeyLayout,
        currency = if (typing.localCurrency) ly.anoma.hex.keyboard.LocalCurrency.local() else null, compactGerman = typing.compactGerman, hungarianQwerty = typing.hungarianQwerty)
    val lines = page.lines
    val alphabet = lines.joinToString("")
    val useHoney = sample.honeycomb && HoneyGrid.supports(alphabet)
    val language = TwoLanguages.second(context, layout.layoutCode)?.let {
        layout.layoutCode.uppercase() + " • " + it.uppercase()
    } ?: layout.label
    val overrideKeys = if(knob==null)typing.drawnKeyColor.keys else null
    val marked = knob!=null || overrideKeys == null && (phone.palette != PhonePalette.Off || Themes.worn(context) && !(borders && Themes.gboard(context)))
    val filledInk = Color(knob?.ink ?: overrideKeys?.ink ?: colours.ink)
    fun readable(value: Color) = if (borders) value else
        Color(ly.anoma.hex.keyboard.legibleOnKeyboard(colours.bare, value.toArgb()))
    val ink = readable(filledInk)
    val keyFill = knob?.cap ?: overrideKeys?.keyFill ?: colours.key
    val plain = knob?.modifier ?: overrideKeys?.keyFill ?: if (phone.uniform) colours.key else colours.modifier
    val deleteFill=knob?.accent?:plain
    val deleteInk=knob?.accentInk?.let{Color(it)}
    val pushed = knob?.cap ?: overrideKeys?.keyPressedFill ?: colours.pressed
    val filledSoft = if(knob!=null)Color(knob.modifierInk)else if (overrideKeys == null && phone.palette == PhonePalette.Off && !phone.uniform && Themes.gboard(context)) Color(colours.quiet) else filledInk
    val soft = readable(filledSoft)
    val hintInk = readable(Color(knob?.quiet ?: overrideKeys?.quiet ?: colours.quiet))
    val measurer = rememberTextMeasurer(64)
    val fontRevision = if (keyFont.download != null) FontAvailability.revision.collectAsState().value else 0
    val font = remember(keyFont, sample.weight, fontRevision) { keyFont.family(context, sample.weight) }
    val hintFont = remember(keyFont, sample.weight, fontRevision) { keyFont.family(context, 500 + sample.weight - KeyLook.REGULAR) }
    val suggestionSide=remember(keyFont,sample.weight,fontRevision){keyFont.typeface(context,keyFont.nearest(450+sample.weight-KeyLook.REGULAR))}
    val suggestionCenter=remember(keyFont,sample.weight,fontRevision){keyFont.typeface(context,keyFont.nearest(700+sample.weight-KeyLook.REGULAR))}
    val suggestionPreview=remember{SuggestionWordsPreview()}
    val shift = painterResource(symbol(if(page.shifted)R.drawable.ic_shift_on else R.drawable.ic_shift))
    val delete = painterResource(symbol(R.drawable.ic_delete))
    val enter = painterResource(symbol(R.drawable.ic_enter))
    val side = painterResource(symbol(if (sideKey == SideKey.Switch) R.drawable.ic_own_globe else R.drawable.ic_emoji))
    val mic = painterResource(symbol(R.drawable.ic_mic))
    val rows = if (numberRow) 5 else 4
    val landscape = context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val normal = ly.anoma.hex.keyboard.KeySize.of(context.resources,typing.heightShare).rows
    val numbered = ly.anoma.hex.keyboard.KeyRows.withNumberRow(normal,landscape)
    val bottom = if (landscape) normal else ly.anoma.hex.keyboard.KeyRows.bottom(normal)
    val digitFraction = if (page.digits == null) 0f else numbered.digits.pitch /
        (numbered.digits.pitch + 3*numbered.letters.pitch + bottom.pitch)
    val rails=sample.rails
    // RowSize.pitch is already in dp. Convert dp to the normalized
    // preview grid once; including Android pixel density here would enlarge
    // both toolbar faces and rail height on high-density phones.
    val units=ROW / normal.pitch.coerceAtLeast(1f)
    val stripBand=(if(landscape)KeyboardMetrics.STRIP_LANDSCAPE else KeyboardMetrics.STRIP)*units
    val editingBand=if(rails.editing.isEmpty())0f else 44f*rails.editHeight/100*units
    val railBand=stripBand+editingBand
    val pictureHeight=rows*ROW+5f+railBand
    val painters=railPainters(look,rails,icons,phone.icons)
    val hint=context.getString(R.string.keyboard_hint_hold)
    val photoBitmap = if(ground==Ground.Photo)Backdrop.photo(context)else null
    val photo=remember(photoBitmap){photoBitmap?.asImageBitmap()}
    val photoBounds=remember(photoBitmap,sample.photoContrast,Themes.changes){
        if(photoBitmap!=null&&sample.photoContrast)Backdrop.photoBounds(context)?:PhotoContrast.Bounds.All else null
    }
    val photoBase=if(borders)colours.keyboard else colours.bare
    val photoQuiet=knob?.quiet?:overrideKeys?.quiet?:colours.quiet
    val photoDecision=remember(photoBounds,photoBase,colours.ink,colours.quiet,filledInk,photoQuiet,veil){
        photoBounds?.let{PhotoContrast.resolve(photoBase,it,Backdrop.photoInks(photoBase,colours.ink,colours.quiet,filledInk.toArgb(),photoQuiet),veil*255/100)}
    }
    val photoCaps=remember(photoDecision,filledInk,photoQuiet){mutableMapOf<Int,Int>()}
    val sceneInk=knobSceneInk(knob,ink.toArgb())
    val backgroundPainter = remember(sample.scene, sample.sceneStrength, colours, borders, sceneInk) {
        BackgroundPainter(sample.scene,if(borders)colours.keyboard else colours.bare,sceneInk,colours.accent,sample.sceneStrength,!borders,vivid=borders)
    }
    val sceneTime=scenePreviewTime(sample.scene,sample.scenePaused||sample.sceneStrength==0,sample.sceneSpeed)
    val motion=remember(sample.scene){BackgroundTouch()}
    LaunchedEffect(pressed){if(pressed!=null&&!sample.scenePaused){
        val row=lines.indexOfFirst{it.contains(pressed,ignoreCase=true)}
        if(row>=0){val index=lines[row].indexOf(pressed,ignoreCase=true);motion.pulse((index+.5f)/lines[row].length,(row+.65f)/rows,android.os.SystemClock.uptimeMillis())}
    }}
    val buddyPreview=remember(sample.buddy,sample.buddyTypingEffects,sample.buddyMicrophone){BuddyPreviewRun()}
    val buddyMicPainter=remember(sample.buddy){BuddyMicrophonePainter()}
    val buddyMic=sample.buddy!=TypingBuddy.Off&&sample.buddyMicrophone
    var buddyLetter by remember(sample.buddy,sample.buddyTypingEffects,sample.buddyMicrophone){mutableStateOf<Char?>(null)}
    var buddyPulse by remember(sample.buddy,sample.buddyTypingEffects,sample.buddyMicrophone){mutableIntStateOf(0)}
    var buddyPressedAt by remember(sample.buddy){mutableLongStateOf(0L)}
    val buddyTime=remember(sample.buddy){mutableLongStateOf(android.os.SystemClock.uptimeMillis())}
    val buddyMoving=if(sample.buddy!=TypingBuddy.Off)buddyMotionAllowed()&&(!buddyMic||sample.buddyMicrophoneMotion)else false
    var greeting by remember(sample.buddy){mutableFloatStateOf(1f)}
    LaunchedEffect(replay,sample.buddy,buddyMoving,buddyMic){
        if(replay==0||sample.buddy==TypingBuddy.Off||!buddyMoving){greeting=1f;return@LaunchedEffect}
        buddyPreview.reset(buddyPulse)
        val start=android.os.SystemClock.uptimeMillis()
        greeting=0f
        while(android.os.SystemClock.uptimeMillis()-start<BuddyHabitat.GREETING_MS&&SceneMotionSetting.enabled(context)){
            androidx.compose.runtime.withFrameNanos{greeting=((android.os.SystemClock.uptimeMillis()-start)/BuddyHabitat.GREETING_MS.toFloat()).coerceIn(0f,1f)}
            delay(20L)
        }
        greeting=1f
    }
    LaunchedEffect(pressed,sample.buddy,sample.buddyTypingEffects,sample.buddyMicrophone,sample.buddyMicrophoneMotion){ if(pressed!=null&&sample.buddy!=TypingBuddy.Off&&sample.buddyTypingEffects&&(!buddyMic||sample.buddyMicrophoneMotion)){
        buddyPressedAt=android.os.SystemClock.uptimeMillis();buddyTime.longValue=buddyPressedAt;buddyLetter=if(buddyMic)null else pressed;buddyPulse++
    } }
    LaunchedEffect(buddyPulse,sample.buddy,buddyMoving,sample.buddyTypingEffects,sample.buddyMicrophone){
        if(buddyPulse==0||sample.buddy==TypingBuddy.Off||!buddyMoving||!sample.buddyTypingEffects)return@LaunchedEffect
        val start=android.os.SystemClock.uptimeMillis()
        val hold=if(buddyLetter=='\b'&&!typing.slideDelete)BuddyHabitat.PREVIEW_DELETE_HOLD_MS else 0L
        val duration=if(buddyMic)sample.buddy.artwork?.let(BuddyMicArt::typingMillis)?:260L else BuddyPainter.PREVIEW_MS+hold
        while(android.os.SystemClock.uptimeMillis()-start<duration&&SceneMotionSetting.enabled(context)){
            androidx.compose.runtime.withFrameNanos{buddyTime.longValue=android.os.SystemClock.uptimeMillis()}
            // Fast for the whole cast/held key and body settle. Once only the
            // little residual marks remain, keep the same quiet cadence as
            // the actual keyboard rather than repainting the full preview.
            delay(if(buddyMic)40L else if(buddyTime.longValue-start<BuddyHabitat.ACTIVE_ACTION_MS+hold)BuddyPainter.FRAME else 54L)
        }
        buddyTime.longValue=android.os.SystemClock.uptimeMillis()
    }
    val knobPainter=remember{KnobPainter()}
    var lastPalette by remember{mutableStateOf(chosenSample.knob)}
    var waveFrom by remember{mutableStateOf<KnobColors?>(null)}
    var waveElapsed by remember{mutableLongStateOf(Long.MAX_VALUE)}
    LaunchedEffect(chosenSample.knob){
        val old=lastPalette;lastPalette=chosenSample.knob
        if(old==chosenSample.knob||old.colors==null||knob==null||!SceneMotionSetting.enabled(context)){
            waveFrom=null;waveElapsed=Long.MAX_VALUE;return@LaunchedEffect
        }
        waveFrom=old.colors
        val start=androidx.compose.runtime.withFrameNanos{it};waveElapsed=0L
        while(waveElapsed<KnobGeometry.WAVE_MS&&SceneMotionSetting.enabled(context))
            androidx.compose.runtime.withFrameNanos{waveElapsed=(it-start)/1_000_000L}
        waveElapsed=Long.MAX_VALUE;waveFrom=null
    }
    val contour = remember { android.graphics.Path() }
    val shape = remember { contour.asComposePath() }
    val description = context.getString(R.string.own_preview_keys)
    Canvas(Modifier.fillMaxWidth().semantics {
        contentDescription = description
        onClick { edit(LookPart.Keys); true }
    }.pointerInput(rows,hand,motion,railBand,knob!=null) {
        detectTapGestures(onPress={point->
            val now=android.os.SystemClock.uptimeMillis()
            if(knob==null)motion.pulse(point.x/size.width.coerceAtLeast(1),point.y/size.height.coerceAtLeast(1),now)
            else{
                val top=size.height*railBand/pictureHeight
                val left=if(hand==Hand.Right)size.width*FREE else 0f
                val width=size.width*(if(hand==Hand.Both)1f else 1f-FREE)
                val height=(size.height-top).coerceAtLeast(1f)
                if(point.x>=left&&point.x<=left+width&&point.y>=top)motion.pulse((point.x-left)/width.coerceAtLeast(1f),(point.y-top)/height,now)
            }
            tryAwaitRelease()
        },onTap={point->
            val share = if (hand == Hand.Both) 1f else 1f - FREE
            val start = .02f + if (hand == Hand.Right) .96f * FREE else 0f
            val x = (point.x / size.width - start) / (.96f * share)
            val row = ((point.y / size.height * pictureHeight - 2.5f-railBand) / ROW).toInt()
            edit(when {
                railBand>0&&point.y/size.height*pictureHeight<railBand -> if(sample.buddy!=TypingBuddy.Off||showCompanionRail)LookPart.Buddies else LookPart.Phone
                x !in 0f..1f || row == rows - 1 && x in .35f.. .75f -> LookPart.Background
                row == rows - 1 || row == rows - 2 && (x < .15f || x > .85f) -> LookPart.Letters
                else -> LookPart.Keys
            })
        })
    }.aspectRatio(100f / pictureHeight).clip(if(phone.roundedTop)RoundedCornerShape(topStart=24.dp,topEnd=24.dp,bottomStart=14.dp,bottomEnd=14.dp)else RoundedCornerShape(14.dp))) {
        val base = Color(if (borders) colours.keyboard else colours.bare)
        when (ground) {
            Ground.Plain -> if (knob==null&&phone.palette == PhonePalette.Frost) drawRect(Brush.linearGradient(listOf(base,Color(ColorUtils.blendARGB(base.toArgb(),colours.sheet,.48f)),base))) else drawRect(base)
            Ground.Gradient -> drawRect(Brush.linearGradient(listOf(base, Color(ColorUtils.blendARGB(base.toArgb(), colours.accent, sample.gradient / 100f)))))
            Ground.Photo -> {
                photo?.let { drawCovering(it) }
                drawRect(base, alpha = if (photo == null) 1f else photoDecision?.let{it.alpha/255f}?:veil/100f)
            }
        }
        val whole = size.width / 100f
        // One-handed, the keys leave the same share free as on the real keyboard.
        val share = if (hand == Hand.Both) 1f else 1f - FREE
        val wide = (size.width - 4f * whole) * share
        val left = 2f * whole + if (hand == Hand.Right) (size.width - 4f * whole) * FREE else 0f
        val key = wide / 10f
        val high = ROW * whole
        val digitHigh = rows * high * digitFraction
        val keysTop=(2.5f+railBand)*whole
        val honeyHigh = (rows * high - digitHigh) / 4f
        val gap = 0.6f * whole
        drawIntoCanvas{canvas->
            val sceneX=if(knob!=null&&hand==Hand.Right)size.width*FREE else 0f
            val sceneTop=if(knob!=null)keysTop-2.5f*whole else 0f
            val sceneWide=if(knob!=null)size.width*share else size.width
            backgroundPainter.draw(canvas.nativeCanvas,sceneX,sceneTop,sceneWide,size.height-sceneTop,sceneTime.floatValue,
                motion.takeIf{BackgroundFrames.moving(context,sample.scene,sample.scenePaused)},android.os.SystemClock.uptimeMillis())
        }
        if(knob!=null)drawIntoCanvas{knobPainter.panel(it.nativeCanvas,KnobBox(0f,0f,size.width,size.height),knob,units*whole)}
        val capFrames=mutableMapOf<Pair<Offset,Size>,Pair<KnobFrame,Float>>()
        fun mechanicalFrame(at:Offset,box:Size,down:Boolean):Pair<KnobFrame,Float>{
            val phase=KnobGeometry.wave(waveElapsed,(at.x+box.width*.5f)/size.width,(at.y-keysTop)/((rows*high).coerceAtLeast(1f)))
            return KnobGeometry.frame(KnobBox(at.x,at.y,at.x+box.width,at.y+box.height),if(down)1f else 0f,phase) to phase
        }
        fun surface(at: Offset, box: Size, colour: Int, special: Boolean = false, space: Boolean = false, honey: Boolean = false,down:Boolean=false) {
            if(knob!=null){
                val (frame,phase)=mechanicalFrame(at,box,down)
                capFrames[at to box]=frame to phase
                val old=waveFrom?.takeIf{phase<.5f}
                val finish=old?.let{knob.previousFill(colour,it)}?:colour
                drawIntoCanvas{knobPainter.cap(it.nativeCanvas,frame,finish,knob,honey)}
                return
            }
            val framed = borders || honey
            val pill = !framed && (special || space)
            if (framed || pill) {
                val tall = if (pill) minOf(box.height, PILL * whole) else box.height
                val corner = if (pill || round && special) tall / 2 else corners * ROUNDEST * whole
                val scene=sample.scene!=BackgroundScene.Off&&sample.sceneStrength>0
                val alpha=if(photoDecision!=null&&!scene&&(colour ushr 24)==255){
                    photoCaps[colour]?:Backdrop.capAlpha(sample.scene,sample.sceneStrength,sample.sceneThrough,true,colour,filledInk.toArgb(),photoQuiet,photoDecision.backing).also{if(photoCaps.size<16)photoCaps[colour]=it}
                }else Backdrop.capAlpha(sample.scene,sample.sceneStrength,sample.sceneThrough,ground==Ground.Photo,colour,filledInk.toArgb(),photoQuiet,photoDecision?.backing)
                val through=alpha/255f
                val shown = Color(colour).let { if (it.alpha == 1f && !(special && marked)) it.copy(alpha = through) else it }
                val top = at.y + (box.height - tall) / 2; val low = if (depth == Depth.Edge && framed) 0.7f * whole * amount else 0f
                val cut = if (honey) Silhouette.Hexagon else if (pill || round && special) Silhouette.Capsule else silhouette
                fun face(fill: Color, y: Float = top, height: Float = tall, style: DrawStyle = Fill) {
                    cut.trace(contour, at.x, y, box.width, height, corner, if (honey) -1 else if (pill || round && special) 100 else sample.detail)
                    drawPath(shape, fill, style = style)
                }
                if (framed) when (depth) {
                    Depth.Edge -> face(Color(ColorUtils.blendARGB(colour or (0xff shl 24), 0xff shl 24, 0.26f)))
                    Depth.Shadow -> for (step in 1..3) face(Color.Black.copy(alpha = 0.06f), top + step * 0.2f * whole * amount)
                    else -> Unit
                }
                val tint = if (depth == Depth.Flat && !space && !special && framed)
                    Color(ColorUtils.blendARGB(shown.toArgb(), colours.ink, sample.intensity * .0016f)) else shown
                face(tint, height = tall - low)
                if (framed && depth in listOf(Depth.Neon, Depth.DoubleLine, Depth.Glass, Depth.Arcade)) {
                    val edge = when (depth) {
                        Depth.Glass -> Color.White.copy(alpha = .6f)
                        Depth.DoubleLine -> ink.copy(alpha = .4f)
                        else -> Color(colours.accent).copy(alpha = .67f)
                    }
                    val stroke = Stroke(maxOf(1f, whole * amount * if (depth == Depth.Neon) .5f else .3f))
                    face(edge, style = stroke)
                    if (depth == Depth.DoubleLine) {
                        val center = Offset(at.x + box.width/2, top+tall/2)
                        scale(.82f, .86f, center) { face(edge, style = stroke) }
                    }
                    if (depth == Depth.Glass || depth == Depth.Arcade) {
                        val glass = depth == Depth.Glass
                        clipRect(at.x, if (glass) top else top + tall * .8f, at.x+box.width, if (glass) top + tall/3 else top+tall) {
                            face(edge.copy(alpha = amount * .15f))
                        }
                    }
                }
                if (framed && depth == Depth.Outline) face(ink.copy(alpha = 0.22f), style = Stroke((1.dp.toPx() * amount).coerceAtLeast(1f)))
            }
        }
        fun cap(row: Int, from: Float, keys: Float, colour: Int, special: Boolean = false, space: Boolean = false,down:Boolean=false): Pair<Offset, Size> {
            val at = Offset(left + from * key + gap, keysTop + row * high + gap * 1.4f)
            val box = Size(keys * key - 2 * gap, high - 2.8f * gap)
            surface(at, box, colour, special, space,down=down)
            return at to box
        }
        fun legend(place:Pair<Offset,Size>,colour:Color,draw:DrawScope.(Pair<Offset,Size>,Color)->Unit){
            val info=if(knob==null)null else capFrames[place]?:capFrames.entries.firstOrNull{
                val center=place.first+Offset(place.second.width*.5f,place.second.height*.5f)
                center.x>=it.key.first.x&&center.x<=it.key.first.x+it.key.second.width&&
                    center.y>=it.key.first.y&&center.y<=it.key.first.y+it.key.second.height
            }?.value
            if(info==null){draw(place,colour);return}
            val (frame,phase)=info
            if(frame.scale<.25f)return
            val old=waveFrom?.takeIf{phase<.5f}
            val tint=if(old==null)colour else Color(when(colour.toArgb()){
                knob?.accentInk->old.accentInk;knob?.modifierInk->old.modifierInk;knob?.quiet->old.quiet;else->old.ink
            })
            val shift=place.first.copy(y=place.first.y+frame.labelShift)
            scale(1f,frame.scale,Offset(frame.well.cx,frame.well.cy)){draw(shift to place.second,tint)}
        }
        fun written(text: String, place: Pair<Offset, Size>, size: Float, colour: Color = ink) =
            legend(place,colour){where,tint->write(measurer,text,where,TextStyle(color=tint,fontFamily=font,fontWeight=FontWeight.Normal,
                fontSize=(size*whole*letters/100f).toSp()))}
        fun drawn(icon: Painter, place: Pair<Offset, Size>, colour: Color = ink) =
            legend(place,colour){where,tint->icon(icon,where,5.4f*whole,tint)}

        var buddyTarget: Pair<Offset,Size>?=null
        var buddyShape=ly.anoma.hex.keyboard.KeyShape.Plain
        fun target(c:Char,place:Pair<Offset,Size>,shape:ly.anoma.hex.keyboard.KeyShape=ly.anoma.hex.keyboard.KeyShape.Plain){
            if(buddyLetter?.equals(c,ignoreCase=true)==true){buddyTarget=place;buddyShape=shape}
        }
        fun drawCompanionRail(){
            val geometry=previewRails(rails,editor.rail(rails,layout),colours,painters,measurer,
                units*whole,editingBand*whole,stripBand*whole,icons==Icons.Google,Themes.gboard(context),phone.icons,landscape,
                sample.buddy!=TypingBuddy.Off&&!buddyMic,layout,hint,buddyMic=buddyMic,sampleWords=editor.words(layout),sideFont=suggestionSide,centerFont=suggestionCenter,wordsPreview=suggestionPreview,knob=knob)
            if(buddyMic)drawIntoCanvas{canvas->
                val elapsed=buddyTime.longValue-buddyPressedAt
                val duration=sample.buddy.artwork?.let(BuddyMicArt::typingMillis)?:260L
                val pulse=if(buddyMoving&&sample.buddyTypingEffects&&buddyPulse>0)BuddyMicArt.pulse(0f,elapsed,duration) else 0f
                buddyMicPainter.draw(canvas.nativeCanvas,sample.buddy,geometry.micCenter,geometry.top+geometry.strip/2,geometry.micFace*.94f,
                    colours.ink,colours.sheet,reaction=maxOf(pulse,if(buddyMoving)kotlin.math.sin(greeting*Math.PI).toFloat().coerceAtLeast(0f)*.40f else 0f),
                    phase=(elapsed.toFloat()/duration).coerceIn(0f,1f))
            }
            if(!buddyMic&&sample.buddy!=TypingBuddy.Off&&geometry.perchWidth>0f)drawIntoCanvas{canvas->
                val point=buddyTarget
                val kind=sample.buddy.artwork?:return@drawIntoCanvas
                val radius=BuddyArt.restRadius(kind,geometry.perchWidth,geometry.strip)
                val homeY=BuddyArt.restCenterY(kind,geometry.top,geometry.strip,radius)
                val center=point?.let{it.first+Offset(it.second.width*.5f,it.second.height*.5f)}
                val contact=buddyContact(buddyShape,silhouette,borders,round)
                val markY=point?.let{contact.markY(it.first.y,it.second.height,radius)}
                val markRoom=point?.let{contact.halfWidth(it.second.width,it.second.height,radius)}
                buddyPreview.keyboard(canvas.nativeCanvas,sample.buddy,geometry.left,geometry.right,size.height,keysTop,geometry.perchWidth,geometry.perchCenter,homeY,radius,
                    center?.x,center?.y,markY,markRoom,buddyPulse,buddyPressedAt,buddyTime.longValue,buddyMoving,greeting,
                    buddyLetter=='\b'&&!typing.slideDelete,pressed=='\b')
            }
        }
        fun letter(row: Int, letterRow: Int, index: Float, span: Float, c: Char, digit: Char?) {
            val down = c == pressed
            val place = cap(row, index, span, if (down) pushed else keyFill,down=down)
            target(c,place)
            val tone = ink
            val glyph = if(page.shifted)ly.anoma.hex.speech.LetterCase.upper(c,page.letterLayout) else c
            val hint = digit ?: page.symbolHint(c, letterRow, sample.hints) ?: ly.anoma.hex.keyboard.ExpandedArabic.halfSpaceHint(page.letterLayout,c)
            if (hint != null) {
                val (at, bounds) = place
                val inset = if(knob!=null)minOf(bounds.width,bounds.height)*.095f else if (borders) silhouette.hintInset(sample.detail) * bounds.width else 0f
                val hintAt = Offset(at.x + bounds.width - 3.35f * whole - inset, at.y + .45f * whole + if(knob!=null)minOf(bounds.width,bounds.height)*.13f else 0f)
                legend(hintAt to Size(2.6f*whole,2.8f*whole),hintInk){where,tint->
                    write(measurer,hint.toString(),where,TextStyle(color=tint,fontFamily=hintFont,fontSize=(2.1f*whole).toSp()))}
                written(ly.anoma.hex.keyboard.ExpandedIndic.display("$glyph"), at.copy(y = at.y + .55f * whole) to bounds, minOf(5f, 615f / letters), tone)
            } else written(ly.anoma.hex.keyboard.ExpandedIndic.display("$glyph"), place, 5f, tone)
        }
        var row = 0
        page.digits?.let { digits ->
            digits.forEachIndexed { i, c ->
                val place = if (!useHoney) cap(row, i.toFloat(), 1f, keyFill,down=c==pressed) else {
                    val cell = wide / digits.length
                    val origin = Offset(left + cell*(i+.025f), keysTop + .025f*digitHigh)
                    val bounds = Size(cell*.95f, digitHigh*.95f)
                    surface(origin,bounds,keyFill,honey = true,down=c==pressed)
                    origin to bounds
                }
                target(c,place,if(useHoney)ly.anoma.hex.keyboard.KeyShape.Honey else ly.anoma.hex.keyboard.KeyShape.Plain);written("$c",place,4.4f)
            }
            row++
        }
        if (useHoney) {
            val pitch = wide / 7
            HoneyGrid.lines(alphabet).forEachIndexed { n, line ->
                line.forEachIndexed { index, c ->
                    val x = left + HoneyGrid.center(n,index) * pitch
                    val y = keysTop + digitHigh + (.5f + n*.75f) * honeyHigh
                    val w = pitch * HoneyGrid.span(n,index) * .95f; val h = honeyHigh * if (HoneyGrid.span(n,index) < 1f) .5f else .95f
                    val bounds = Offset(x-w/2, y-h/2) to Size(w,h)
                    target(if(c=='<')'\b' else c,bounds,ly.anoma.hex.keyboard.KeyShape.Honey)
                    val down=c==pressed||c=='<'&&pressed=='\b'
                    surface(bounds.first,bounds.second,if(knob!=null&&(c=='<'||c=='↵'))deleteFill else if(down)pushed else if(c.isLetter())keyFill else plain,honey=true,down=down)
                    when (c) {
                        '^' -> drawn(shift, bounds, filledSoft)
                        '<' -> drawn(delete,bounds,deleteInk?:filledSoft)
                        '↵' -> if(knob!=null)written("↵",bounds,5f,Color(knob.accentInk))else written("↵",bounds,5f,filledInk)
                        ' ' -> Unit
                        '#' -> written("☺\n123", bounds, 2.6f, filledSoft)
                        '.' -> written(",\n.", bounds, 3f, filledSoft)
                        '?' -> written("!\n?", bounds, 3f, filledSoft)
                        else -> written((if(page.shifted)ly.anoma.hex.speech.LetterCase.upper(c,page.letterLayout) else c).toString(), bounds, 5f, filledInk)
                    }
                }
            }
            drawCompanionRail()
            return@Canvas
        } else {
            val columns = KeyboardMetrics.columns(lines)
            val span = 10f / columns
            val sideWidth = KeyboardMetrics.sideWidth(page, lines) * span
            lines.forEachIndexed { n, line ->
                if (n == 2) {
                    drawn(shift, cap(row, 0f, sideWidth, plain), soft)
                    val remove=cap(row,10f-sideWidth,sideWidth,if(knob!=null)deleteFill else if(pressed=='\b')pushed else plain,down=pressed=='\b')
                    target('\b',remove);drawn(delete,remove,deleteInk?:soft)
                }
                val kana=n==1&&page.letterLayout=="ja"
                val start=if(kana)KeyboardMetrics.KANA_CONVERSION*span else (columns-line.length)*span/2f
                val letterSpan=if(kana)(10f-start)/line.length else span
                if(kana)written("変",cap(row,0f,start,plain,special=true),4.4f,filledSoft)
                line.forEachIndexed { i,c->letter(row,n,start+i*letterSpan,letterSpan,c,page.hint(n,i)) }
                row++
            }
        }
        fun spaceLabel(bar: Pair<Offset,Size>) {
            if (!sample.spaceName) return
            if (phone.cornerLanguage) {
                val (origin,bounds)=bar
                written(layout.layoutCode.uppercase(),origin+Offset(bounds.width*.62f,bounds.height*.55f) to Size(bounds.width*.34f,bounds.height*.4f),2.1f,soft)
            } else written(language,bar,2.8f,soft)
        }
        val compact = phone.compactRow && !page.swiftKey && !useHoney && voice == VoiceKey.None && sideKey in listOf(SideKey.Comma,SideKey.Emoji)
        if (compact) {
            written(if(ly.anoma.hex.keyboard.ExpandedArabic.applies(page.letterLayout))page.digitSet.take(3)else "123",cap(row,0f,1.25f,plain,special=true),3.1f,filledSoft)
            drawn(side,cap(row,1.25f,1.1f,keyFill))
            val bar=cap(row,2.35f,5.15f,if(pressed==' ')pushed else if(borders)keyFill else ink.toArgb() and 0xffffff or 0x1a000000,space=true,down=pressed==' ')
            target(' ',bar,ly.anoma.hex.keyboard.KeyShape.Space);spaceLabel(bar)
            drawn(enter,cap(row,7.5f,2.5f,if(marked)colours.accent else plain,special=true),if(marked)Color(colours.accentInk)else filledSoft)
            drawCompanionRail()
            return@Canvas
        }
        written(if(ly.anoma.hex.keyboard.ExpandedArabic.applies(page.letterLayout))page.digitSet.take(3)else if (page.swiftKey) "123" else "?123", cap(row, 0f, 1.5f, plain, special = true), 3.1f, filledSoft)
        val combined = sideKey == SideKey.Comma && !page.swiftKey && voice != VoiceKey.HoldComma
        val beside = sideKey != SideKey.None && !combined
        val first = beside && page.swiftKey
        if (beside) drawn(side, cap(row, if (first) 1.5f else 2.5f, 1f, keyFill))
        val comma = cap(row, if (first) 2.5f else 1.5f, 1f, plain)
        fun hint(place: Pair<Offset, Size>, glyph: Painter) {
            val (origin, bounds) = place
            icon(glyph, origin.copy(x = origin.x + bounds.width * .54f) to Size(bounds.width * .44f, bounds.height * .4f), 2.8f * whole, soft)
        }
        if (voice == VoiceKey.Comma) {
            drawn(mic, comma, soft)
            if (combined) hint(comma, side)
        } else if (combined) {
            icon(side, comma.first.copy(y = comma.first.y - 2.4f * whole) to comma.second, 3.4f * whole, soft)
            written(page.commaText, comma.first.copy(y = comma.first.y + whole) to comma.second, 5f, soft)
        } else {
            written(page.commaText, comma, 5f, soft)
            if (page.swiftKey || voice == VoiceKey.HoldComma) hint(comma, mic)
        }
        val space = if (beside) 3.5f else 2.5f
        val bar = cap(row, space, 7.5f - space, if(pressed==' ')pushed else if (borders) keyFill else ink.toArgb() and 0xffffff or 0x1a000000, space = true,down=pressed==' ')
        target(' ',bar,ly.anoma.hex.keyboard.KeyShape.Space);spaceLabel(bar)
        cap(row, 7.5f, 1f, plain).let { if (voice == VoiceKey.Period) drawn(mic, it, soft) else {
            written(page.periodText, it, 5.4f, soft)
            if (voice == VoiceKey.HoldPeriod) hint(it, mic)
        } }
        drawn(enter, cap(row, 8.5f, 1.5f, if (marked) colours.accent else plain, special = true),
            if (marked) Color(colours.accentInk) else filledSoft)
        drawCompanionRail()
    }
}

private fun DrawScope.drawCovering(photo: ImageBitmap) {
    val share = minOf(photo.width / size.width, photo.height / size.height)
    val part = IntSize((size.width * share).toInt(), (size.height * share).toInt())
    drawImage(photo, IntOffset((photo.width - part.width) / 2, (photo.height - part.height) / 2), part,
        dstSize = IntSize(size.width.toInt(), size.height.toInt()))
}

internal fun DrawScope.write(measurer: TextMeasurer, text: String, place: Pair<Offset, Size>, style: TextStyle) {
    val (at, box) = place
    val centered = style.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    val measured = measurer.measure(text, centered, softWrap = false, maxLines = 2)
    val ratio = minOf(1f, box.width * .94f / measured.size.width.coerceAtLeast(1), box.height / measured.size.height.coerceAtLeast(1))
    val laid = if (ratio == 1f) measured else measurer.measure(text, centered.copy(fontSize = style.fontSize * ratio), softWrap = false, maxLines = 2)
    drawText(laid, topLeft = Offset(at.x + (box.width - laid.size.width) / 2, at.y + (box.height - laid.size.height) / 2))
}

internal fun DrawScope.icon(icon: Painter, place: Pair<Offset, Size>, side: Float, colour: Color) {
    val (at, box) = place
    translate(at.x + (box.width - side) / 2, at.y + (box.height - side) / 2) {
        with(icon) { draw(Size(side, side), colorFilter = ColorFilter.tint(colour)) }
    }
}

/** A row's height, a pill's height and the part one-handed leaves free, in hundredths of the width or as a share. */
private const val ROW = 13.6f
private const val PILL = 9f
private const val FREE = 0.17f
/** A keycap's corner for each percent of [KeyLook.corners], in hundredths of the width. */
private const val ROUNDEST = 0.043f
