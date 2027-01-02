"""Exact relevant real callers and their preview/exception boundaries (source only)."""
from pathlib import Path
src=Path(__file__).resolve().parents[3]/'android/app/src/main/java/ly/anoma/hex'
def read(p):return (src/p).read_text()
calls={
 'MainActivity.kt':['ConcentricPill.labeled(high,mark.width,normal,limits.maxWidth,title.width+gap)','mark.placeRelative','title.placeRelative','RoundedCornerShape(50)','loose.hasBoundedWidth'],
 'keyboard/StripView.kt':['ConcentricPill.labeled(dp(30), markWidth, dp(12))','ConcentricPill.labeled(dp(32), dp(16), dp(12))','setLayerHeight(0, dp(32))','setCompoundDrawablesRelativeWithIntrinsicBounds(undoMark','else dp(13)','setCompoundDrawablesRelative(context.getDrawable(host.paints.icon(part.kind.icon))','Gravity.CENTER_VERTICAL or Gravity.START'],
 'keyboard/VoicePill.kt':['ConcentricPill.labeled(dp(46)-2*dp(5), dp(18), dp(12))','val inset = (dp(UNDO)-dp(18))/2','LayoutParams(dp(UNDO), dp(46)','LayoutParams(dp(SIDE), -1, Gravity.START)','LayoutParams(dp(SIDE), -1, Gravity.END)'],
 'own/keyboard/Pictures.kt':['ConcentricPill.labeled(dp(34), dp(26), dp(10))','LayoutParams(dp(26), dp(26))','LayoutParams.WRAP_CONTENT, dp(34)'],
 'keyboard/EmojiSearchPanel.kt':['ConcentricPill.markPx(dp(40f),dp(20f))','ConcentricPill.labeled(dp(36f),dp(20f),dp(12f))','LayoutParams(dp(40f), dp(40f))','marginStart = dp(46f)'],
 'own/anywhere/AnywhereWindow.kt':['ConcentricPill.radius(one.h.toFloat())','val capsule=list&&corner>=height/2f','ConcentricPill.labeled(height,dp(21),dp(5),width,textRoom)','context.resources.configuration.layoutDirection','val direction=if(context.resources.configuration.layoutDirection==View.LAYOUT_DIRECTION_RTL)','target(tile(action,look.menuStyle==AnywhereMenuStyle.Dial&&b.w>=dp(96),b.w,b.h),b)','tile(it,true,panel.w,dp(54))','dp(142),dp(50),dp(5)'],
 'own/recording/RecorderDock.kt':['ConcentricPill.labeled(visibleHeight,dot.layoutParams.width,0,room,timeRoom).leading','val natural=dp(48)+2*dp(3)','if(expanded)0 else 2*dp(7)','LayoutParams(dp(48),dp(48))'],
 'own/meeting/MeetingBar.kt':['ConcentricPill.labeled(painted,dp(8),dp(12))','addView(dot, LayoutParams(dp(8), dp(8)))','LayoutParams(dp(50), -1)'],
 'own/keyboard/ExpressiveButton.kt':['ConcentricPill.labeled((high-2*inset).coerceIn(0,room),mark,normal,room','setCompoundDrawablesRelative(glyph,null,null,null)','minimumHeight = dp(if (large) 56 else 48)','if(mark==0){super.onMeasure','if(large)0 else dp(4)'],
 'keyboard/FloatingSurface.kt':['FloatingRailShape.Capsule->ConcentricPill.radius(dp(height).toFloat())','FloatingRailShape.Soft->dp(12).toFloat()','FloatingRailShape.Rounded->dp(7).toFloat()','if(form==FloatingRailShape.Capsule)ConcentricPill.radius((dp(48)-dp(height)).toFloat()) else 0f','val shift=when(key){cancel->-offset;done->offset;else->0f}','addView(cancel, LinearLayout.LayoutParams(dp(48), -1))','addView(done, LinearLayout.LayoutParams(dp(48), -1))','val faceDp=minOf(reference.roundToInt(),height-6)'],
 # Preview and live renderers are literally identical, no synthetic geometry
 # substituted into the actual production draw path.
 'own/motion/MotionPage.kt':['AndroidView(factory = { ly.anoma.hex.keyboard.FloatingSurface(it) }'],
 'keyboard/FloatingGesturePreviewHost.kt':['FloatingSurface(context,FloatingSurface.Actions('],
 'keyboard/FloatingDictation.kt':['FloatingSurface(context, FloatingSurface.Actions('],
 'own/anywhere/AnywhereSpeechWindow.kt':['FloatingSurface(context,FloatingSurface.Actions('],
 'own/anywhere/AnywherePreviewHost.kt':['AnywhereWindow(context,selection,{},this)'],
 'own/anywhere/AnywhereService.kt':['AnywhereWindow(this,::choose,::unavailable)'],
 'own/recording/RecorderPreviewHost.kt':['RecorderDock(context,R.string.recording_preview_title'],
 'own/annotate/AnnotatePen.kt':['RecorderDock(context,R.string.annotate_recording'],
 'own/meeting/MeetingService.kt':['RecorderDock(ctx,R.string.meeting_recording'],
 'own/audio/AudioAttachmentService.kt':['RecorderDock(context, R.string.audio_attachment'],
 'keyboard/AudioAttachmentBar.kt':['RecorderDock(context, R.string.audio_attachment'],
 # Existing intentional exceptions are not converted into capsules.
 'SettingsSurface.kt':['const val SWITCH_HEIGHT = 26','const val SWITCH_PADDING = 3','const val SWITCH_THUMB = 20'],
 'SettingsControls.kt':['Modifier.size(38.dp, 23.dp)','Spacer(Modifier.size(17.dp)','padding(3.dp)'],
 'own/settings/ModelRanking.kt':['RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp)'],
 'feedback/FeedbackForm.kt':['heightIn(min = 48.dp).padding(horizontal = 14.dp)'],
 'own/keyboard/BarTools.kt':['cornerRadius = 16 * density','orientation = LinearLayout.VERTICAL'],
 'keyboard/InlineAutofill.kt':['The service builds the chips','Hex only lays them out'],
 'keyboard/DotScopeView.kt':['if (bar == null || scene.fills) return','at.matrix.mapPoints(point)'],
}
for path,checks in calls.items():
 data=read(path)
 for check in checks:assert check in data,(path,check)
print(f"Exact {len(calls)} source paths / {sum(map(len,calls.values()))} layout, owner, preview and exclusion bindings; source only, not Android rendering.")
