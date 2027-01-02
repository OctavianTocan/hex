#!/usr/bin/env python3
"""Bind actual Android pressure capture to the native package; arithmetic is a host model."""
from pathlib import Path
import math
root=Path(__file__).resolve().parents[3];base=root/'android/app/src/main/java/ly/anoma/hex/own/annotate'
ink=(base/'AnnotateInk.kt').read_text();pressure=(base/'InkPressure.kt').read_text()
model=(root/'crates/router/src/model.rs').read_text();render=(root/'crates/capture/src/render.rs').read_text();video=(base/'AnnotateVideoCapture.kt').read_text()
checks=[
 'event.getToolType(index)' in pressure and 'MotionEvent.TOOL_TYPE_STYLUS' in pressure,
 'getMotionRange(MotionEvent.AXIS_PRESSURE,event.source)' in pressure,
 'InputDevice.SOURCE_STYLUS' in pressure and 'max-min>=.01f' in pressure,
 '((raw-min)/(max-min)).coerceIn(0f,1f)' in pressure,
 'prior+(next-prior)*alpha' in pressure and 'smooth.pow(1.25f)' in pressure,
 'coerceIn(.75f,24f)' in pressure and 'released&&raw<=min' in pressure,
 'getHistoricalPressure(index,i)' in ink and 'getHistoricalEventTime(i)' in ink,
 'samples(event,event.actionIndex,true)' in ink and 'event.getPressure(index),released' in ink and 'to(px,py,at,pressure,release)' in ink,
 'event.findPointerIndex(finger)' in ink and 'event.getPointerId(event.actionIndex)==finger' in ink,
 'MotionEvent.FLAG_CANCELED' in ink and 'MotionEvent.ACTION_CANCEL -> cancelStroke()' in ink,
 'if(style.mode==InkMode.Pin)null else InkPressure.forPointer' in ink,
 'sample.width-(drawing.last?.width?:sample.width)' in ink,
 'if(drawing.pressure==null&&drawing.style.mode!=InkMode.Laser)drawing.path.quadTo' in ink,
 'now.outline.addCircle(here.x,here.y,r,Path.Direction.CW)' in ink,
 'canvas.drawPath(one.outline,paint)' in ink and 'canvas.drawPath(one.path,paint)' in ink,
 'record.put("inkPressure",done.inkPressure).put("inkWidths",done.inkWidths)' in ink,
 'now.inkPressure.put(sample.pressure);now.inkWidths.put(sample.width.toDouble())' in ink,
 'pub ink_pressure: Vec<u16>' in model and 'pub ink_widths: Vec<f32>' in model,
 'self.ink_pressure.len() == count' in model and 'self.ink_widths.len() == count' in model,
 'pressures.push(self.ink_pressure[index])' in model and 'widths.push(self.ink_widths[index])' in model,
 'if let Some(widths) = stroke.pressure_widths()' in render,
 'line(frame, a, b, radius(i), radius(j), color)' in render,
 'android_pressure_sweep_is_visibly_variable_and_invalid_series_stays_legacy' in render,
 'pressure_roundtrip_and_rebase_keep_each_width_with_its_actual_point' in model,
 'eglSwapBuffers(display,recording)' in video, # actual overlay pixels, not guessed path replay
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
# Pressure curve: calibrated clamping, monotonic force and time smoothing.
cases=0
for brush in (2,4,6,9,12):
 for minimum,maximum in [(0,1),(.2,1.4),(-.1,2.1)]:
  for dt in (1,4,8,16,40,100):
   s=None;previous=None
   for i in range(101):
    raw=minimum+(maximum-minimum)*i/100
    p=max(0.,min(1.,(raw-minimum)/(maximum-minimum)))
    alpha=min(.76,.28+min(40,dt)*.012)
    s=p if s is None else s+(p-s)*alpha
    w=round(max(.75,min(24,brush*(.45+1.55*s**1.25))),2)
    assert .75<=w<=24
    if previous is not None:assert w>=previous
    previous=w;cases+=1
   assert previous>brush*1.7
print(f'{len(checks)} actual source bindings; {cases} independent calibration/smoothing model cases. Kotlin/Rust target tests and actual S Pen/visual footage are separate.')
