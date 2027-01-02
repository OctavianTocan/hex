#!/usr/bin/env python3
"""Independent receiving-side Python zipfile streaming, CRC and ZIP64 size."""
import hashlib,pathlib,sys,zipfile
p=pathlib.Path(sys.argv[1])/"annotation-exports"/"zip64-synthetic.zip"
with zipfile.ZipFile(p)as z:
 assert set(z.namelist())=={"annotation.json","summary.md","contact-sheet.png","recording.mp4","transcript.txt"}
 v=z.getinfo("recording.mp4")
 assert v.file_size==4294967333 and v.extract_version>=45
 count=0;last=0
 with z.open(v)as f:
  while b:=f.read(1024*1024):count+=len(b);last=b[-1]
 assert count==4294967333 and last==42
 assert z.read("transcript.txt")==b"Synthetic fixture."
print(f"Receiving ZIP64 streaming checked {count} media bytes through CRC, exact entry set; archive {p.stat().st_size}B.")
