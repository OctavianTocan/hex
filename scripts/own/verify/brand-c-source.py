#!/usr/bin/env python3
"""Check selected C geometry, actual own-overlay and brand callers.
Optional --preview renders the original vector into a local user-owned evidence PNG.
"""
from pathlib import Path
import xml.etree.ElementTree as ET
import re,math,argparse,subprocess
root=Path(__file__).resolve().parents[3];res=root/'android/app/src';ns='{http://schemas.android.com/apk/res/android}'
color=ET.parse(res/'own/res/drawable/h4x_launcher_mark.xml').getroot();mono=ET.parse(res/'own/res/drawable/h4x_brand_mark.xml').getroot()
cp=[(p.attrib[ns+'pathData'],p.attrib[ns+'fillColor']) for p in color.findall('path')];mp=[(p.attrib[ns+'pathData'],p.attrib[ns+'fillColor']) for p in mono.findall('path')]
assert len(cp)==7 and [c for _,c in cp]==['#C5AEFF']*2+['#F4FFFD']*3+['#62EFDA']*2
assert [d for d,_ in cp]==[d for d,_ in mp] and all(c=='#FFFFFF' for _,c in mp)
def points(path):
 tok=re.findall(r'[MLQZ]|-?\d+(?:\.\d+)?',path);i=0;out=[];cur=(0,0)
 while i<len(tok):
  op=tok[i];i+=1
  if op=='Z':break
  x,y=map(float,tok[i:i+2]);i+=2
  if op=='Q':
   x2,y2=map(float,tok[i:i+2]);i+=2
   out.extend(((1-t)**2*cur[0]+2*(1-t)*t*x+t*t*x2,(1-t)**2*cur[1]+2*(1-t)*t*y+t*t*y2) for t in (n/24 for n in range(1,25)))
   cur=(x2,y2)
  else:cur=(x,y);out.append(cur)
 return out
polys=[points(d) for d,_ in cp]
# Adaptive foreground 54% of 108 / 64; maximum radial face must fit inside the official 66dp safe circle.
maxrad=max(math.hypot(x-32,y-32)*108*.54/64 for poly in polys for x,y in poly)
assert maxrad<33
bounds=[(min(x for x,y in p),min(y for x,y in p),max(x for x,y in p),max(y for x,y in p)) for p in polys]
assert max(bounds[i][3] for i in [0,1])<min(bounds[i][1] for i in [2,3,4]) and max(bounds[i][3] for i in [2,3,4])<min(bounds[i][1] for i in [5,6])
for row in [[0,1],[2,3,4],[5,6]]:
 assert all(bounds[a][2]<bounds[b][0] for a,b in zip(row,row[1:]))
launcher=(res/'own/res/mipmap-anydpi-v26/ic_launcher.xml').read_text();assert launcher.count('android:inset="23%"')==2 and '@drawable/h4x_brand_mark' in launcher
assert '#281847' in (res/'main/res/values/colors.xml').read_text()
assert (res/'main/res/drawable/h4x_brand_mark.xml').read_bytes()==(res/'main/res/drawable/hex_mark.xml').read_bytes()
assert subprocess.check_output(['git','diff','--name-only','a7332651','--','android/app/src/main/res/drawable/hex_mark.xml','android/app/src/main/res/drawable/h4x_launcher_mark.xml','android/app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml'],cwd=root)==b''
for path in ['main/java/ly/anoma/hex/MainActivity.kt','main/java/ly/anoma/hex/HexSettings.kt','main/java/ly/anoma/hex/own/speech/PlaybackService.kt','own/java/ly/anoma/hex/updates/UpdateLook.kt']:
 assert 'R.drawable.h4x_brand_mark' in (res/path).read_text()
assert 'R.drawable.hex_mark' in (res/'main/java/ly/anoma/hex/keyboard/StripView.kt').read_text()
parser=argparse.ArgumentParser();parser.add_argument('--preview');a=parser.parse_args()
if a.preview:
 import struct,zlib
 # 2x supersampled original vector, pure stdlib and no image/SDK installation.
 n=800;pixels=bytearray(bytes.fromhex('F4FFFD')*(n*n))
 def fill(y,x1,x2,color):
  x1=max(0,int(math.ceil(x1)));x2=min(n,int(math.floor(x2))+1)
  if x2>x1:pixels[(y*n+x1)*3:(y*n+x2)*3]=color*(x2-x1)
 bg=bytes.fromhex('281847')
 for y in range(40,760):
  dy=max(0,182-y,y-618);cut=142-math.sqrt(max(0,142*142-dy*dy));fill(y,40+cut,759-cut,bg)
 scale=720*108*.54/72/64;ox=400-32*scale;oy=400-32*scale
 for pp,(_,c) in zip(polys,cp):
  poly=[(ox+x*scale,oy+y*scale) for x,y in pp];poly.append(poly[0]); rgb=bytes.fromhex(c[1:])
  for y in range(max(0,int(min(y for x,y in poly))),min(n,int(max(y for x,y in poly))+1)):
   yy=y+.5; xs=sorted(a[0]+(yy-a[1])*(b[0]-a[0])/(b[1]-a[1]) for a,b in zip(poly,poly[1:]) if (a[1]<=yy<b[1])or(b[1]<=yy<a[1]))
   for x1,x2 in zip(xs[::2],xs[1::2]):fill(y,x1,x2,rgb)
 raw=bytearray()
 for y in range(0,n,2):
  raw.append(0)
  for x in range(0,n,2):
   idx=(y*n+x)*3
   for c in range(3):raw.append((pixels[idx+c]+pixels[idx+3+c]+pixels[idx+n*3+c]+pixels[idx+n*3+3+c]+2)//4)
 def chunk(kind,data):return struct.pack('>I',len(data))+kind+data+struct.pack('>I',zlib.crc32(kind+data)&0xffffffff)
 Path(a.preview).write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',n//2,n//2,8,2,0,0,0))+chunk(b'IDAT',zlib.compress(raw))+chunk(b'IEND',b''))
print(f'7 identical color/monochrome paths, nonoverlapping 2/3/2 rows; max adaptive radius {maxrad:.3f}dp <33dp; own overlay and brand callers checked, functional dictate mark unchanged.')
