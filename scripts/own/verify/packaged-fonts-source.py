#!/usr/bin/env python3
"""Actual 38 existing optional font pins and selection/face routes, not Android rendering."""
import hashlib
from pathlib import Path
import struct
import re
root=Path(__file__).resolve().parents[3]
main=root/'android/app/src/main';assets=main/'assets'
manifest=assets/'optional-fonts.tsv'
assert hashlib.sha256(manifest.read_bytes()).hexdigest()=='3d696ce47032e1cc8c68754f201961cb3773b73f6ac5fa83dd768f256d544f1e'
rows=[];counts={};bytes_by={};names_seen=set();copyright_count=license_count=0
for row in manifest.read_text().splitlines():
 kind,name,n,sha=row.split('\t');n=int(n)
 f=(main/'res/font'/f'{name}.ttf') if kind=='resource' else assets/'smart'/f'{name}.ttf'
 data=f.read_bytes();assert len(data)==n and hashlib.sha256(data).hexdigest()==sha and (kind,name) not in names_seen
 assert data[:4] in (b'\0\1\0\0',b'OTTO',b'true')
 names_seen.add((kind,name));counts[kind]=counts.get(kind,0)+1;bytes_by[kind]=bytes_by.get(kind,0)+n
 # Exact embedded metadata fields, no actual font text/copyright dumps.
 count=struct.unpack_from('>H',data,4)[0]
 tables={struct.unpack_from('>4sIII',data,12+i*16)[0]:struct.unpack_from('>4sIII',data,12+i*16)[2:] for i in range(count)}
 at,length=tables[b'name'];assert at+length<=n
 _,number,strings=struct.unpack_from('>HHH',data,at)
 ids={struct.unpack_from('>HHHHHH',data,at+6+i*12)[3] for i in range(number)}
 copyright_count+=0 in ids;license_count+=13 in ids or 14 in ids
 rows.append((kind,name,n))
assert counts=={'resource':30,'smart':8} and bytes_by=={'resource':6871480,'smart':10985732}
assert all((main/'res/font'/f'{f}.ttf').is_file() for f in ('font_google','inter_variable'))
for name,digest in {
 'fonts-ofl.txt':'519af175eedc4801ee294a28d94f150109c8763e1362c7ccfb8865760c4fb206',
 'gpu-lexer.txt':'caae30cf8a9f7cd5771af8c15e25e877c0fd5fa14a081099786fff1574777e42',
 'ecogpt.txt':'db50269a43edeabfc14ed86771385b8594a3a4da6ffe739528fdf1d816495954',
 'openmono-ofl.txt':'1cd7104eb5b154ededc31554380a42d73aff422da1be1e726e3317581b6b4962',
}.items():assert hashlib.sha256((assets/'licenses'/name).read_bytes()).hexdigest()==digest
src=main/'java/ly/anoma/hex/own/appearance'
pack=(src/'PackagedFonts.kt').read_text();key=(src/'KeyFont.kt').read_text();smart=(src/'SmartFonts.kt').read_text();picker=(src/'FontPickerPage.kt').read_text()
checks=[
 'private val core=setOf(R.font.font_google,R.font.inter_variable)' in pack,
 'val packagedResources get() = listOf(file,bold).filter { it!=0 }.distinct()' in key,
 'if(bundled(context,id))Font.Builder(context.resources,id)' in pack and 'else pin(context,id)?.let{verified(context,it)}?.let{Font.Builder(it)}' in pack,
 'if(bundledSmart(context,id))Font.Builder(context.assets,"smart/$id.ttf")' in pack and 'else smartPin(context,id)?.let{verified(context,it)}?.let{Font.Builder(it)}' in pack,
 'fontHeader{context.resources.openRawResource(id)}' in pack and 'fontHeader{context.assets.open("smart/$id.ttf")}' in pack,
 'file.length()!=pin.bytes' in pack and 'digest.digest().joinToString(""){"%02x".format(it)}!=pin.sha' in pack,
 'else PackagedFonts.resourceBuilder(context,if(bold!=0&&weight>=600)bold else file)' in key and 'if(file!=0&&bold==0)face.setWeight(weight)' in key,
 '''if(this==Inter)"'wght' $weight, 'opsz' 14" else "'wght' $weight"''' in key,
 'if(file==0)PackagedFonts.smartBuilder(context,smart!!.id)' in key,
 'download?.let { return it.typeface(context,nearest(weight)) ?: Google.typeface(context,Google.nearest(weight)) }' in key,
 'return found ?: if(this==Google)Typeface.create(Typeface.SANS_SERIF,weight,false)' in key and '.getOrNull()?.also{made[key]=it}' in key,
 'PackagedFonts.smartBuilder(context,id)?.build() ?: return@runCatching null' in smart,
 'private fun current(context:Context)=KeyLook(context).font to SmartFont.chosen(context)' in pack,
 'font.packagedResources.filter{it !in core}' in pack and 'smart?.let{chosen->' in pack,
 '(selection.first.download?.validates(context)?:true)' in pack and 'copies(context,selection).all{verified(context,it.pin,fresh=true)!=null}&&selection==current(context)' in pack,
 'if(selection!=current(context))return false' in pack and 'Files.move(part.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)' in pack,
 'return selection==current(context)&&readyForSlim(context)' in pack,
 'if(PackagedFonts.available(context,it))FontStatus.Installed else FontStatus.Unavailable' in picker,
 'if (status(font) == FontStatus.Installed)' in picker and 'FontStatus.Unavailable -> stringResource(R.string.fonts_optional_unavailable)' in picker,
 'if (status == FontStatus.Installed)' in picker and 'Text("Aa",fontFamily = family' in picker,
 'https://' not in pack and 'download(' not in pack and 'URLConnection' not in pack,
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
assert {name for kind,name in names_seen if kind=='resource'}==set(re.findall(r'R.font.(\w+)',key))-{'font_google','inter_variable'}
print(f'{len(checks)} source bindings; {len(rows)} exact retained font files, {bytes_by} raw bytes; metadata copyright {copyright_count}/{len(rows)}, license info {license_count}/{len(rows)}; 4 exact local license/notice pins. No external publication, Android run or binary removal.')
