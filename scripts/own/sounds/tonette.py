"""Pack the MIT-licensed Tonette UI library without re-encoding.
From the repository root, pass the zip from https://tonette.maybepratik.com/library/tonette-all.zip.
Requires mutagen 1.47.0. No network access at build time or at runtime.
"""
import hashlib
from io import BytesIO
from pathlib import Path
import re
import sys
import zipfile

from mutagen.mp3 import MP3

assets = Path('android/app/src/main/assets')
source = Path(sys.argv[1])
digest = hashlib.sha256(source.read_bytes()).hexdigest()
if digest != "24c2142195e381de7a050f67d8d8c65c84deff3eee97eced9c0416de6a632ab9":
    raise ValueError("Check upstream contents and licence before updating")
bank = bytearray()
index = []
with zipfile.ZipFile(source) as archive:
    for entry in archive.namelist():
        if not entry.endswith('.mp3'):
            continue
        match = re.fullmatch(r'tonette-all/presets/([a-z0-9-]+)/sounds/([a-z0-9-]+)\.mp3', entry)
        if not match:
            raise ValueError(entry)
        group, sound = match.groups()
        data = archive.read(entry)
        ms = round(1000 * MP3(BytesIO(data)).info.length)
        if ms <= 0 or ms > 5000:
            raise ValueError((entry, ms))
        index.append(f"{group}/{sound}\t{len(bank)}\t{len(data)}\t{ms}\t{hashlib.sha256(data).hexdigest()}\n")
        bank.extend(data)
    if len(index) != 4571:
        raise ValueError("Incomplete Tonette bank")
    (assets / 'licenses/tonette.txt').write_bytes(archive.read("tonette-all/LICENSE"))
(assets / 'tonette.bin').write_bytes(bank)
(assets / 'tonette.tsv').write_text(''.join(index))
