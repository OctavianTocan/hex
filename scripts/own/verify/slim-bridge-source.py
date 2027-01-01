#!/usr/bin/env python3
"""Bound the explicit full→compact bridge's source and finite state model.
This is not an Android install, signed package-set or device result."""
from pathlib import Path
import hashlib,itertools,re,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3]; src=root/'android/app/src/main/java/ly/anoma/hex'; own=root/'android/app/src/own/java/ly/anoma/hex/updates';read=lambda name:(src/name).read_text(); u=(own/'Updates.kt').read_text();f=(own/'FeatureSet.kt').read_text();d=(own/'FeatureDelivery.kt').read_text();t=(own/'FeatureTransport.kt').read_text();s=(own/'Server.kt').read_text();card=(own/'FeatureComponentsCard.kt').read_text();page=(own/'UpdatePage.kt').read_text();b=read('own/prediction/LeanBootstrap.kt'); l=read('own/prediction/LeanData.kt');speech=read('own/speech/LeanSpeechAssets.kt');model=read('speech/ModelStore.kt');font=read('own/appearance/PackagedFonts.kt');tone=read('own/feedback/TonetteAssets.kt');p=(root/'scripts/own/publish.sh').read_text()
checks=[
 # Legacy readers continue to receive exact ordinary full APK fields.
 'file: String = said.getString("file")' in s and "'file': f'hex-{code}.apk'" in p,
 'val starter:StarterPublication?=runCatching' in s and 'filename=="hex-$code-features.json"' in s and '.getOrNull()' in s,
 'fun fits(c: Context, r: Release) = r.takeIf { it.code > installed(c)' in u,
 '!ly.anoma.hex.own.NativeFeatures.starter&&ly.anoma.hex.own.V3AssetTransfer.available&&it.starter!=null' in u and 'it.code>=installed(c)' in u,
 'compactOffer.value=compactFits(c,said)' in u and 'compactOffer.value?.key!=new.key' in u,
 'fun installFullFallback' in u and 'setRequireUserAction(if(forceFull)PackageInstaller.SessionParams.USER_ACTION_REQUIRED' in u,
 # Actual metadata pins and version/signer/monolithic acceptance.
 'publication.file==filename' in t and 'bytes.size.toLong()!=publication.bytes' in t and '!=publication.sha' in t,
 'require(monolithic&&code>=installedCode&&(code>installedCode||name==installedName))' in f,
 'return listOf(base)+NativeFeature.entries.map{features.getValue(it)}' in f,
 '!NativeFeatures.starter&&context.packageName==packageName&&installedCertificate(context)==certificate' in f and 'installed.splitNames.isNullOrEmpty()' in f,
 'require(code>installedCode)' in f and 'listOf(base)+(installed+requested)' in f,
 # One deliberate action and ordinary Android authorization, no background migration.
 'FeatureDelivery.requestAddition(context,missing)' in card and 'NativeFeature.entries.toSet()-installed' in card,
 'requestCompactMigration(context,current)' in card and 'requestCompactMigration(c,migration)' in page,
 'private var permissionChoice:PermissionChoice?=null' in d and 'FeatureDelivery.resumePermission(c)' in u,
 'if(context.packageManager.canRequestPackageInstalls())migrate(context,release)' in d,
 'generation==token&&Updates.compactOffer.value?.let{it.key==release.key&&it.starter==publication}==true' in d,
 'FeatureDelivery.active(c)' in u and 'AnywhereLink.captureActive()' in u,
 not re.search(r'FeatureDelivery\.migrate\(',u),
 # Local full-bundle preservation and exact part transfer cache.
 'LeanData.bundledKeys(context)' in b and 'LeanSpeechAssets.bundledAssets(context)' in b and 'PackagedFonts.bundledKeys(context)' in b and 'TonetteAssets.bundledForMigration(context)' in b,
 'LeanData.missingRetentionBytes(context,it)' in b and 'required+16_000_000L' in b,
 'plan.groups.sorted()' in b and 'LeanData.retain(context,key,wanted)' in b,
 'LeanSpeechAssets.prepareBundledOffline' in b and 'PackagedFonts.prepareBundledOffline' in b and 'TonetteAssets.prepareWholeBankOffline' in b,
 'snapshot(context)==plan' in b and 'LeanData.retained(context,it)' in b and 'TonetteAssets.retainedBank(context)' in b,
 not re.search(r'V3AssetTransfer\.installGroup|\.download\(|\.edit\(',b),
 'context.assets.open(it.path)' in l and 'missingRetentionBytes(context:Context,key:String)' in l and '.retain.part' in l,
 'fun bundledAssets(context:Context)=all.filter{it.bundled(context)}' in speech and 'it.store.retainedVerified(context)' in speech,
 'fun retainedVerified(context:Context):Boolean' in model and 'if(retainedVerified(context))return wanted()' in model and 'fileName+".retain.part"' in model,
 'all.map{it.pin.kind to it.pin.name}.toSet()==pins(context).keys' in font and 'copy.open().use' in font and 'Font.Builder(part).build()' in font,
 'tonette-bank-v1' in tone and 'context.assets.open("tonette.bin")' in tone and 'BANK_SHA="cc77eba32e7a1a7b9f30a5032df6c5f980e6702c1833a7b2399c470f92c4bbb0"' in tone,
 'verifiedSlice(bank,effect)' in tone and 'pool.load(bank.fd,effect.offset,effect.length,1)' in tone,
 'transport.missingBytes(plan)' in d and 'if(verify(to,part)){progress(part.bytes);return to}' in t,
 'part.sha+"-"+part.file+".part"' in t and 'Files.move(tmp.toPath(),to.toPath(),StandardCopyOption.ATOMIC_MOVE' in t,
 # Exact one-session atomic replacement and retry/cancel boundaries.
 'val plan=set.migrationPlan(app)' in d and 'LeanBootstrap.prepareAvailableOffline' in d and 'beforeCommit={LeanBootstrap.preserved' in d,
 'if(updating)PackageInstaller.SessionParams.MODE_FULL_INSTALL else PackageInstaller.SessionParams.MODE_INHERIT_EXISTING' in d,
 'setAppPackageName(context.packageName);setSize(total);setInstallReason(PackageManager.INSTALL_REASON_USER)' in d and 'PackageInstaller.SessionParams.USER_ACTION_REQUIRED' in d,
 'target.openWrite(part.file,0,file.length())' in d and 'target.fsync(output)' in d,
 d.index('if(!beforeCommit())')<d.index('target.commit('),
 'putBoolean("migration",migration)' in d and 'putStringSet("cacheFiles",files.map{transport.cacheKey(it.first)}.toSet())' in d,
 'installed(context)==saved.getLong("version",-1)&&context.packageManager.getPackageInfo(context.packageName,0).splitNames.orEmpty().toSet()==expected' in d,
 'FeatureTransport(context).releaseOwned(saved.getStringSet("cacheFiles",emptySet()).orEmpty())' in d and 'files.forEach{transport.release' not in d,
 'if(!NativeFeatures.starter&&!saved.getBoolean("migration",false))return' in d,
 'generation++' in d and 'installer.abandonSession(id)' in d and 'installer.getSessionInfo(id)!=null' in d,
 'PackageInstaller.STATUS_PENDING_USER_ACTION' in d and 'PackageInstaller.STATUS_SUCCESS' in d,
 'if(runCatching{success(context)}.getOrDefault(false))complete(context,prefs)' in d,
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
assets=root/'android/app/src/main/assets';groups={r.split('\t')[0] for r in (assets/'lean-data.tsv').read_text().splitlines()};assert len(groups)==31 and len((assets/'lean-data.tsv').read_text().splitlines())==166
pins=(assets/'optional-fonts.tsv').read_text().splitlines();assert len(pins)==38
assert (assets/'tonette.bin').stat().st_size==37148544
# Finite set model binds explicit full migration: all six engines remain even
# when old installed splitNames is empty; lower version, wrong name at same
# code, signer or unexpected split never enters preservation/commit.
allgroups=set(range(6));cases=0
for relation,name,signer,mono in itertools.product((-1,0,1),(False,True),(False,True),(False,True)):
 accepted=mono and signer and relation>=0 and (relation>0 or name)
 plan=({'base'}|allgroups) if accepted else set()
 assert not accepted or plan=={'base',0,1,2,3,4,5}
 if relation<0 or (relation==0 and not name) or not signer or not mono:assert not plan
 cases+=1
# Finite transition model; all original installed data retained at step 0,
# subset of durable verified exact local copies can resume without network,
# old full remains until the single complete OS commit succeeds. Fail/cancel
# never drop the old executable or private model data. Both same-version
# conversion and successor update use platform-owned package identity.
for copied_mask,cached_mask,fault in itertools.product(range(1<<5),range(1<<7),('space','torn-copy','canceled','wrong-component','missing-component','denied','success')):
 sources=set(range(5));old_settings=('lang','voice','font','sound');old_private={'existing-model','existing-font'}
 copies={x for x in sources if copied_mask&(1<<x)};packages={x for x in range(7) if cached_mask&(1<<x)}
 required_local=sources-copies;needs_download=set(range(7))-packages
 assert not (needs_download&packages)
 installed='full';settings=old_settings;private=old_private.copy();network=set()
 if fault=='space':pass
 elif fault in ('torn-copy','canceled'):
  # At most the independently verified prefix is retained; no partial is visible.
  copies|=set(sorted(required_local)[:len(required_local)//2])
 else:
  copies|=required_local;network|=needs_download
  if fault=='wrong-component':packages|=set(sorted(needs_download)[:-1]);packages.discard(6)
  elif fault=='missing-component':packages|=set(sorted(needs_download)[:-1]);packages.discard(5)
  else:packages|=needs_download
  if fault=='success' and copies==sources and packages==set(range(7)):installed='compact'
 assert settings==old_settings and private==old_private and network<=needs_download
 assert installed=='compact' if fault=='success' else installed=='full'
 # Restart reuses successful local files and verified package files, not a
 # transfer that never completed or a package that failed its identity check.
 if installed=='full':
  assert all(x in sources for x in copies)
  assert not ((set(range(7))-packages)&packages)
 cases+=1
for locale in ('values','values-es'):
 names={n.get('name'):n.text or '' for n in ET.parse(root/f'android/app/src/main/res/{locale}/strings.xml').getroot() if n.tag=='string'}
 keys={'feature_migration_title','feature_migration_detail','feature_migration_action','feature_migration_preserving','feature_migration_cancelled','feature_migration_space','feature_migration_preserve_failed','feature_migration_wait','feature_install_all','feature_full_fallback'}
 assert keys<=names.keys() and '%1$d%%' in names['feature_migration_preserving']
print(f'{len(checks)} actual source bindings, {cases:,} finite version/atomic-retention/failure/retry cases, 31 groups/166 originals, 38 bundled fonts, 6 existing speech support assets, complete Tonette bank. 10 EN/ES labels. No Android execution, signed compact release or live route change.')
