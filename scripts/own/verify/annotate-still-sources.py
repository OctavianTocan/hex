#!/usr/bin/env python3
"""Deterministic synthetic screen-signature/retention comparison, not Android QA.
No device, screenshots, audio, external app events or user content.
"""
from pathlib import Path
ROOT=Path(__file__).resolve().parents[3]
BASE=ROOT/'android/app/src/main/java/ly/anoma/hex/own/annotate'
POLICY=(BASE/'StillChange.kt').read_text(); STILLS=(BASE/'AnnotateStills.kt').read_text()
G=64
assert all(x in POLICY for x in ('GRID=64','TILE=8','energy>=b.size*4','changed>=b.size/20','strong[it]>=4&&local[it]>=180','ROUTINE=240','IMPORTANT=120','ROUTINE_BYTES=96L*1024*1024','IMPORTANT_BYTES=96L*1024*1024','12+(t.coerceAtLeast(0L)/2500L).toInt()','8+(t.coerceAtLeast(0L)/6000L).toInt()'))
assert all(x in STILLS for x in ('SAMPLE_MS=80L','SETTLE_MS=140L','MOTION_MS=1250L','TRANSIENT_MIN_MS=65L','TRANSIENT_GAP_MS=420L','next.setOnImageAvailableListener','(!closing&&(!collecting||generation!=epoch))','val t=frame.t','if(t<=keptAt)','padded=reuse?.takeIf','made.promoteStill(keptAt,reason.wire,at)'))

def gray(rgb):return (rgb[0]*54+rgb[1]*183+rgb[2]*19)>>8

def old_change(a,b):
    pairs=[((y*G//48)*G+x*G//48) for y in range(48) for x in range(48)]
    return sum(abs(gray(a[i])-gray(b[i])) for i in pairs)>len(pairs)*4

def change(a,b):
    energy=changed=0;local=[0]*64;strong=[0]*64
    for i,(x,y) in enumerate(zip(a,b)):
        d=max(abs(x[c]-y[c]) for c in range(3));energy+=d;changed+=d>=16
        tile=(i//G//8)*8+(i%G//8)
        if d>=12:local[tile]+=d
        if d>=22:strong[tile]+=1
    if energy>=len(b)*4 or changed>=len(b)//20:return 'Global'
    if any(v>=4 and e>=180 for v,e in zip(strong,local)):return 'Local'
    return 'Same'

base=[(128,128,128)]*(G*G)
def region(frame,left,top,w,h,color):
    out=frame.copy()
    for y in range(top,top+h):
        for x in range(left,left+w):out[y*G+x]=color
    return out

menu=region(base,24,24,6,6,(230,230,230))
hue=region(base,8,8,8,8,(250,91,128)) # equal-ish luma, different hue
large=region(base,0,0,64,32,(220,220,220))
noise=region(base,3,3,1,1,(255,255,255))
assert not old_change(base,menu) and change(base,menu)=='Local'
assert not old_change(base,hue) and change(base,hue)=='Local'
assert old_change(base,large) and change(base,large)=='Global'
assert not old_change(base,noise) and change(base,noise)=='Same'
print('exact controlled color signatures: small menu and isoluminant hue missed by old whole-screen luminance, accepted by new local RGB; large transition retained and single-pixel noise rejected')

# Fixed timeline has two short-lived and persistent small visual states,
# settled scroll result, page change, explicit marker on unchanged content,
# and a late state after earlier routine budget exhaustion. This samples a
# pure synthetic grid, not actual Android frame timings or compressed files.
def state(t):
    if 1050<=t<1180:return 'menu',menu
    if 2000<=t<3000:return 'hue',hue
    if 3600<=t<4800:
        y=min(30,(t-3600)//48)
        return 'moving',region(base,0,y,64,20,(220,220,220))
    if 4800<=t<5500:return 'scroll settled',region(base,0,30,64,20,(220,220,220))
    if 5500<=t<7000:return 'page change',large
    return 'ordinary',base

def baseline():
    shown=seen=None;kept=-1;out=[]
    for t in range(700,7200,220):
        label,frame=state(t);moving=seen is not None and old_change(seen,frame);seen=frame
        changed=shown is None or old_change(shown,frame)
        if changed and (not moving or t-kept>=1500):out.append((t,label));shown=frame;kept=t
    return out

def candidate():
    shown=None;previous=None;out=[];since=None;last_transient=-10000
    def keep(t,label,frame):
        nonlocal shown
        out.append((t,label));shown=frame
    for t in range(700,7200,80):
        label,frame=state(t)
        if shown is None:keep(t,label,frame);continue
        delta=change(shown,frame)
        if delta=='Same':
            if previous is not None and t-previous[0]>=65 and t-last_transient>=420:
                keep(*previous);keep(t,label,frame);last_transient=t
            previous=None;since=None;continue
        if previous is not None and change(previous[2],frame)=='Same':
            if t-previous[0]>=140:keep(*previous);previous=None;since=None
            continue
        if since is None:since=t
        previous=(t,label,frame)
        if t-since>=1250:keep(*previous);previous=None;since=t
    return out
old,new=baseline(),candidate();labels=('menu','hue','scroll settled','page change');starts={'menu':1050,'hue':2000,'scroll settled':4800,'page change':5500}
for label in labels:
    a=next((t-starts[label] for t,name in old if name==label),None);b=next((t-starts[label] for t,name in new if name==label),None)
    print(f'{label}: old first sampled retained offset {a}, new {b} ms')
print('modeled retained frames',len(old),'→',len(new),'visual event recall',sum(any(name==label for _,name in old) for label in labels),'→',sum(any(name==label for _,name in new) for label in labels),'of',len(labels))
# Pure late quota witness: old routine count=240 stops forever; a new recording
# spent only the allotted early 12+120000/2500=60 at 2 min, so at 9 min 228
# routine allocations are available and separate important/explicit reserve remains.
assert min(240,12+120000//2500)==60 and min(240,12+540000//2500)==228
assert min(96,8+540000//6000)==96
print('late-session quota witness: raw prior at240 permanently blocked, new routine allowance60 at120s /228 at540s; separate important cap120, inferred<=96, actual raw-file caps96+96MiB. No real WebP size or phone latency claimed.')
