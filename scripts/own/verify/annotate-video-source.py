#!/usr/bin/env python3
"""Source bindings and deterministic arithmetic only; no hardware codec claim."""
from pathlib import Path
import itertools,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];base=root/'android/app/src/main/java/ly/anoma/hex/own'
read=lambda n:(base/n).read_text()
stills=read('annotate/AnnotateStills.kt');capture=read('annotate/AnnotateVideoCapture.kt');finish=read('annotate/AnnotateVideoFinish.kt')
service=read('annotate/AnnotateService.kt');store=read('annotate/AnnotateStore.kt');export=read('annotate/AnnotateExport.kt');ui=read('annotate/AnnotateActivity.kt')
native=(root/'android/annotate/src/lib.rs').read_text()
checks=[
 stills.count('projection.createVirtualDisplay(')==1,
 'there.surface=null' in stills and 'there.resize(w,h,density);there.surface=output' in stills,
 'withVideo&&display==null&&now<readyAt' in stills,
 'encoder.attach(w,h,next.surface,on){frame->recordVideo(frame)}' in stills,
 'collecting&&generation==epoch' in stills and 'video?.detach()' in stills,
 'video?.stillConsumed()' in stills and '!stillPending&&allowed()' in capture,
 'video?.close(save,clock()*1000L)' in stills,
 'loseVideo()' in stills and 'display?.surface=reader?.surface' in stills,
 'MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)' in capture,
 'COLOR_FormatSurface' in capture and 'codec.createInputSurface()' in capture,
 'SurfaceTexture(name)' in capture and 'new.updateTexImage();new.getTransformMatrix(matrix)' in capture,
 'samplerExternalOES' in capture and 'eglPresentationTimeANDROID(display,recording,at*1000L)' in capture,
 'eglSwapBuffers(display,recording)' in capture and 'eglSwapBuffers(display,pictures)' in capture,
 'KEY_MAX_B_FRAMES,0' in capture and 'at>lastWritten' in capture,
 'if(key&&muxer!=null&&at-segmentFirst>=30_000_000L)finishSegment(at)' in capture,
 'Files.move(file.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE)' in capture,
 'RandomAccessFile(file,"rw").use{it.fd.sync()}' in capture,
 'codec.signalEndOfInputStream();drain(true)' in capture,
 'MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)' in finish,
 'open.audioRanges(available,true).filter{it.to>from&&it.from<to}' in finish,
 'if(ranges.isEmpty()||!open.sound.isFile||to<=from)return false' in finish,
 'bytes.fill(0,0,n*2)' in finish and 'wave.readFully(bytes,((first-cursor)*2).toInt(),((last-first)*2).toInt())' in finish,
 'parts.zipWithNext().all{(a,b)->a.to<=b.from}' in finish,
 'check(parts.all{sameFormat(format,videoFormat(it))})' in finish,
 'piece.from-first,piece.to-first' in finish and 'first,end,available,voice' in finish,
 'check(validMovie(part,hasAudio))' in finish and 'StandardCopyOption.ATOMIC_MOVE' in finish,
 'open.finishAudio(committed)' in service and service.index('open.finishAudio(committed)')<service.index('open.finishVideo(committed)')<service.index('open.finish()'),
 'AnnotateLook(this).video' in service and 'new.videoRequested()' in service,
 'if(withVideo)runCatching{new.videoRequested()}' in service and 'AnnotateAlerts.VIDEO' in service,
 'all.put("video",movie.file.name).put("videoOffsetMs"' in store,
 'all.put("videoParts",JSONArray(parts.map' in store,
 'AtomicFile(File(folder, AnnotateStore.KEPT)).delete()' in store and store.index('AtomicFile(File(folder, AnnotateStore.KEPT)).delete()')<store.index('AnnotateVideoFinish.parts(folder).forEach'),
 'AnnotateVideoFinish.validMovie(File(folder,"recording.mp4"),existing.first)' in store,
 'add(data.optString("audio",""));add(data.optString("video",""))' in export and 'data.optJSONArray("videoParts")' in export,
 'video_offset_ms: kept.video_offset_ms' in native and 'video: Option<String>' in native and 'videoParts' in native,
 'saved.getBoolean("video",false)' in read('annotate/AnnotateLook.kt'),
 'AnnotationVideoSetting()' in ui and 'AnnotationVideoSetting(revision)' in read('recording/RecorderLookRows.kt'),
 'one.video||one.videoIncomplete' in ui,
 'AudioRecord' not in capture and 'AudioRecord' not in finish,
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
# Arithmetic mirrors the explicitly bounded letterbox and sparse-audio mapping;
# this is not execution of Kotlin/GL/MediaCodec.
assert '1280.0/maxOf(width,height)' in capture and 'toInt()/16*16' in capture
cases=0
for w,h,W,H in itertools.product((64,320,720,1080,1920,2400),(64,320,720,1080,1920,2400),(320,576,720,1280),(320,576,720,1280)):
 scale=min(W/w,H/h);a=max(1,min(W,int(w*scale)));b=max(1,min(H,int(h*scale)))
 x=(W-a)//2;y=(H-b)//2
 assert 0<=x<x+a<=W and 0<=y<y+b<=H
 assert abs((W-2*x)-a)<=1 and abs((H-2*y)-b)<=1
 factor=min(1.,1280/max(w,h));a=max(16,int(w*factor)//16*16);b=max(16,int(h*factor)//16*16)
 assert a%16==b%16==0 and max(a,b)<=1280
 cases+=1
for from_us,to_us in itertools.product((0,62500,700000,1000000,1234567),(1000000,2000000,2500000)):
 if to_us<=from_us:continue
 start=from_us*16000//1000000;end=to_us*16000//1000000
 ranges=((1200,4800),(16000,22000),(32000,35100))
 expected={n for a,b in ranges for n in range(max(a,start),min(b,end))}
 for cursor in range(start,end,2048):
  n=min(end-cursor,2048)
  actual={k for a,b in ranges for k in range(max(cursor,a),min(cursor+n,b))}
  assert actual=={k for k in expected if cursor<=k<cursor+n}
 cases+=1
names=('annotate_video','annotate_video_note','annotate_video_interrupted','annotate_video_fallback','annotate_video_saved','annotate_video_saved_note')
for lang in ('values','values-es'):
 e=ET.parse(root/f'android/app/src/main/res/{lang}/annotate.xml').getroot();found={x.attrib['name'] for x in e}
 assert set(names)<=found
print(f'{len(checks)} actual source bindings; {cases} independent geometry/audio arithmetic cases; {len(names)} paired EN/ES labels. Actual codec playback and capture not run.')
