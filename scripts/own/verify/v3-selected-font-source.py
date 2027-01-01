#!/usr/bin/env python3
"""Selected optional font pins and picker/atomic install source checks; no font reads/network/build."""
import json,pathlib
root=pathlib.Path(__file__).resolve().parents[3];a=root/'android/app/src/main/assets'
d=json.loads((root/'scripts/own/assets/optional-host-ledger.json').read_text());o={x['sha256']:x['bytes'] for x in d['objects']};pins=[x.split('\t') for x in (a/'optional-fonts.tsv').read_text().splitlines()];assert len(pins)==38 and all(o[s]==int(n) for k,f,n,s in pins)
src=root/'android/app/src/main/java/ly/anoma/hex/own/appearance';p=(src/'PackagedFonts.kt').read_text();u=(src/'FontPickerPage.kt').read_text()
checks=['if(!V3AssetTransfer.available||font.download!=null||!stillWanted())return false' in p,'copies(context,font to font.smart).filter' in p,'!fontHeader(copy.open)&&verified(context,copy.pin,fresh=true)==null' in p,'V3AssetTransfer.Part(0,0L,pin.bytes,pin.sha)' in p,'Font.Builder(part).build()' in p,'StandardCopyOption.ATOMIC_MOVE' in p,'return stillWanted()&&available(context,font)' in p,'PackagedFonts.missingBytes(context,font)' in u,'LaunchedEffect(packagedRequest,chosen)' in u,'remember(packagedRequest){MutableStateFlow(0L)}' in u,'job.isActive&&KeyLook(context).font==mine.prior' in u,'if(packagedRequest!=mine||chosen!=mine.prior)return@LaunchedEffect' in u,'if(mine.font!=mine.prior)choose(mine.font)' in u,'packagedRequest=null;packagedRevision++' in u,'font.download.download(context)' in u,'is FontStatus.PackagedAvailable' in u,'is FontStatus.PackagedRetry' in u,'FontRow(font, font == chosen, status(font))' in u]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
print(len(checks),'source bindings and',len(pins),'exact font pins,',sum(int(n) for k,f,n,s in pins),'raw bytes; no network or Android build')
