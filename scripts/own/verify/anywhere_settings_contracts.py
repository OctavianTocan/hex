#!/usr/bin/env python3
"""Source-bound direct Settings action and small five-target geometry model."""
from pathlib import Path
import math
import subprocess
ROOT=Path(__file__).resolve().parents[3]
base=ROOT/'android/app/src/main/java/ly/anoma/hex/own/anywhere'
def read(n):return (base/(n+'.kt')).read_text()
look,fan,window,service,settings=[read(n) for n in ('AnywhereLook','AnywhereFan','AnywhereWindow','AnywhereService','AnywhereSettings')]
assert 'Settings(R.string.own_tool_settings,R.drawable.ic_settings)' in look
assert 'val recorders get() = entries.filter { it != Settings }' in look
assert 'val menuActions get()=shortcuts+AnywhereAction.Settings' in look
assert 'AnywhereAction.recorders.firstOrNull' in look and 'value.filter{it in AnywhereAction.recorders}' in look
assert 'AnywhereAction.recorders.forEachIndexed' in settings and 'if(next.isNotEmpty())' in settings
schema=(base.parent/'config/SettingsSchema.kt').read_text()
assert 'Takes.Order(AnywhereAction.recorders.associate' in schema
assert 'val actions=look.menuActions' in window and 'lastActions=actions;' in window and 'buildMenu(relative,current,actions,opening)' in window
assert 'actions.zip(plan.tiles)' in window and 'actions.forEach{addView(tile(it,true)' in window
assert 'count !in 1..5' in fan
assert '4->listOf(105,120,135,150);else->listOf(130,145,160,175,190,205)' in fan
branch=service.split('if(action==AnywhereAction.Settings){',1)[1].split('// The global control stays visible',1)[0]
assert service.index('if(!running||AnywhereLink.captureActive()||AnywhereLink.pending)return')<service.index('if(action==AnywhereAction.Settings){')
for token in ['if(AnywhereLink.visiblePanel)return','Intent(this,MainActivity::class.java)',
              'Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP',
              'startActivity(launch)','AnywhereLink.pending()','window?.hide()','sync()','return']:
    assert token in branch,token
for token in ['RecorderLauncher','AnywhereDock.','capture.cancel(','stopSelf(','Intent.FLAG_ACTIVITY_CLEAR_TOP','AnywhereLink.pending(action)']:
    assert token not in branch,token
assert 'AnywhereAction.Settings->return' in service
# Preserve the actual recorder-intent block, not just its name.
old=subprocess.check_output(['git','show','10dd26024104aaf996e52331fb30ff7b86c8aeea:android/app/src/main/java/ly/anoma/hex/own/anywhere/AnywhereService.kt'],cwd=ROOT,text=True)
body=lambda s:s.split('// The global control stays visible',1)[1].split('    override fun onConfigurationChanged',1)[0]
assert body(service).replace('            AnywhereAction.Settings->return // never mark a settings launch as a recording\n','')==body(old)

# Small finite source-bound fan arithmetic mirror, not compiled Kotlin or
# an actual animation/touch test. Standard and narrow phone edges, center
# and corners, same body that enters the fan.
def rnd(v):return math.floor(v+.5)
def plan(w,h,size,x,y,density):
    tw,th,gap,step,limit=[rnd(v*density) for v in (72,58,4,4,138)]
    cx=x+size/2;cy=y+size/2
    body=(x,y,size,size)
    def inside(t):X,Y,W,H=t;return 0<=X and 0<=Y and X+W<=w and Y+H<=h
    def overlap(a,b):return a[0]<b[0]+b[2]+gap and b[0]<a[0]+a[2]+gap and a[1]<b[1]+b[3]+gap and b[1]<a[1]+a[3]+gap
    pref=0 if abs(w/2-cx)+abs(h/2-cy)<1 else math.atan2(h/2-cy,w/2-cx)
    start=size//2+min(tw,th)//2+gap
    for radius in range(start,max(start,limit)+1,max(step,1)):
        for offset in (0,1,-1,2,-2,3,-3,4,-4,5,-5,6,-6,7,-7,8):
            for deg in (130,145,160,175,190,205):
                direction=pref+offset*math.pi/8;spread=deg*math.pi/180
                ts=[(rnd(cx+math.cos(direction+spread*(i/4-.5))*radius-tw/2),rnd(cy+math.sin(direction+spread*(i/4-.5))*radius-th/2),tw,th) for i in range(5)]
                if all(inside(t) and not overlap(t,body) for t in ts) and all(not overlap(a,b) for i,a in enumerate(ts) for b in ts[i+1:]):
                    return 'fan'
    for columns in (2,1):
        rows=(5+columns-1)//columns
        W=columns*tw+(columns-1)*gap;H=rows*th+(rows-1)*gap
        if W>w or H>h:continue
        for X,Y in [(x-W-gap,rnd(cy-H/2)),(x+size+gap,rnd(cy-H/2)),(rnd(cx-W/2),y-H-gap),(rnd(cx-W/2),y+size+gap)]:
            p=(max(0,min(w-W,X)),max(0,min(h-H,Y)),W,H)
            if inside(p) and not overlap(p,body):return 'grid'
    spaces=[(0,0,x-gap,h),(x+size+gap,0,w-x-size-gap,h),(0,0,w,y-gap),(0,y+size+gap,w,h-y-size-gap)]
    return 'scroll' if any(a[2]>=tw and a[3]>=th for a in spaces) else 'none'

out={}
for d in (1,2.625,3.5):
    for W,H in ((230,380),(320,640),(360,820),(600,700),(700,300)):
        w,h=rnd(W*d),rnd(H*d)
        for size in (48,65,96):
            s=rnd(size*d)
            for ax,ay in ((0,0),(0,500),(500,500),(1000,0),(1000,500),(1000,1000)):
                actual=plan(w,h,s,rnd((w-s)*ax/1000),rnd((h-s)*ay/1000),d)
                assert actual!='none',(W,H,d,size,ax,ay)
                if W==360 and H==820 and size==65 and (ax,ay)==(1000,500):assert actual=='fan'
                out[actual]=out.get(actual,0)+1
print("Settings route separate from all recorder launches; old recorder block identical.")
print("Five-target finite geometry prefix:",out,"; no Android runtime or animation claim.")
