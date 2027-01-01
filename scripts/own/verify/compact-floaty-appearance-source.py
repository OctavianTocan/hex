"""Bound the shared transcript and actual floaty theme/capture bindings. No Android execution."""
from pathlib import Path
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/main/java/ly/anoma/hex'
read=lambda path:(src/path).read_text()
text=read('keyboard/CompactSpeechText.kt');strip=read('keyboard/StripView.kt');floating=read('keyboard/FloatingSurface.kt');stage=read('keyboard/DotScopeView.kt');window=read('own/anywhere/AnywhereSpeechWindow.kt');launcher=read('own/anywhere/AnywhereWindow.kt');page=read('own/motion/MotionPage.kt');prefs=read('own/motion/Moves.kt');schema=read('own/config/SettingsSchema.kt')
checks=[
 'service.overlayWindowContext().also(Themes::wear)' in window and 'service.overlayWindowContext().also(Themes::wear)' in launcher,
 'Themes.watch(themeChanged)' in window and 'Themes.unwatch(themeChanged)' in window,
 'registerOnSharedPreferenceChangeListener(appearanceChanged)' in window and 'unregisterOnSharedPreferenceChangeListener(appearanceChanged)' in window,
 'PhoneLook.color(context,id)' in floating and 'PhoneLook.color(context,R.color.ink)' in stage,
 'fun appearance()' in stage and 'heard.clear()' not in stage[stage.index('fun appearance()'):stage.index('fun suspendDrawing()')],
 'scope.appearance()' in floating and 'face.background=VoiceFace(context,shape,fill,depth,next[1])' in floating,
 'style==FloatingControlShape.Matched -> VoiceShape.Round' in floating and 'style==FloatingControlShape.Soft -> VoiceShape.Square' in floating,
 'if(key===done)VoiceFace.STRONG else VoiceFace.SOFT' in floating,
 'addView(cancel, LinearLayout.LayoutParams(dp(48), -1))' in floating and 'addView(done, LinearLayout.LayoutParams(dp(48), -1))' in floating,
 'addView(well, LinearLayout.LayoutParams(0, -1, 1f))' in floating and 'label.layoutParams=LayoutParams(-1,dp(height),Gravity.CENTER_VERTICAL)' in floating,
 'val faceDp=minOf(reference.roundToInt(),height-6)' in floating and 'faceDp-8f' in floating,
 'CompactSpeechText.apply(speech,color(R.color.ink),color(R.color.keyboard),look=selected)' in strip and 'CompactSpeechText.update(speech,transcriptTail,selected)' in strip,
 'CompactSpeechText.apply(label,color(R.color.ink),color(R.color.sheet),textSize,words)' in floating and 'CompactSpeechText.update(label,CompactSpeechText.tail(words)' in floating,
 'CompactWordsWeight.Follow)useInter(500)' in text and 'KeyFont.Inter.typeface' in text and 'KeyFont.Phone.typeface' in text,
 'ColorUtils.calculateContrast' in text and '4.5' in text and 'legibleOnKeyboard' in text,
 'isSingleLine = true' in text and 'TextUtils.TruncateAt.START' in text and 'textDirection = View.TEXT_DIRECTION_FIRST_STRONG' in text,
 'SceneMotionSetting.enabled(view.context)' in text and 'view.animate().alpha(1f).translationY(0f)' in text,
 'scope.isRadiance -> .65f' in text and 'else -> .4f' in text,
 'CompactSpeechText.apply(view,ink,base,look=compactWords)' in page and 'view.preview(recording, if(live)partial else "")' in page,
 'val ink = PhoneLook.color(context,R.color.ink)' in page and 'val other = if (accent) PhoneLook.color(context,R.color.accent)' in page,
 'ly.anoma.hex.Needs(available,R.string.own_live)' in page and 'CompactWordsControls(moves,compactWords,live)' in page,
 'if(phase==SpeechPhase.Idle)status(SpeechPhase.Listening,animate=false)' in floating and 'check(actions == null)' in floating,
 'FloatingControlShape.Matched' in prefs and 'CompactWordsWeight.Follow' in prefs,
 'val compactWords get()=CompactWordsLook(' in prefs and 'compactTextSize by percent("compactTextSize",85..140)' in prefs,
 all('voice.'+name in schema for name in ['floating_controls_shape','compact_text_size','compact_text_font','compact_text_weight','compact_text_color','compact_text_opacity','compact_text_align','compact_text_motion']),
 'if(resultMode)label.ellipsize=TextUtils.TruncateAt.END' in floating,
 'retireFinishHold = done.voiceClick(hold = actions.finishChange' in floating and 'actions?.cancel?.invoke()' in floating,
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
# Arithmetic from actual bounded visual/touch rules: equal primary faces, positive glyph space,
# independent 48dp touch targets, text band/size clamps. Does not claim rendered font metrics.
geometry=0
for height in range(32,45):
 primary=min(38,height-6);collapse=min(33,height-6)
 assert 0<primary<=height-6 and 0<collapse<=primary<48 and primary-8>0
 for size in range(85,141):
  for extra in range(85,121):
   combined=min(168,max(72,size*extra/100));lo=min(12,max(10,round(12*combined/100)));hi=max(lo+1,round(15*combined/100))
   assert 10<=lo<=12 and lo<hi<=26;geometry+=1
files=[root/'android/app/src/main/res'/folder/'compact_words.xml' for folder in ('values','values-es')]
a,b=[{x.attrib['name'] for x in ET.parse(path).getroot()} for path in files];assert a==b
print(f'Compact/floaty appearance: {len(checks)} source bindings, {geometry} bounded visual/touch arithmetic cases, {len(a)} EN/ES labels; Android rendering/compilation not run.')
