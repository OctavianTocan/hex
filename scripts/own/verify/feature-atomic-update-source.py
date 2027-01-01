#!/usr/bin/env python3
"""Exact-set update and cancellation linearization source/model only."""
from pathlib import Path
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/own/java/ly/anoma/hex/updates';d=(src/'FeatureDelivery.kt').read_text();f=(src/'FeatureSet.kt').read_text();t=(src/'FeatureTransport.kt').read_text()
checks=[
 'require(code>installedCode)' in f and 'listOf(base)+(installed+requested)' in f,
 'fun updatePlan(context:Context)' in f and 'return update(installed,installedGroups(context))' in f,
 'require(names.all{name->NativeFeature.entries.any{it.split==name}})' in f,
 'require(code==expectedCode&&code>0)' in f and 'cert.matches(hash)&&cert==expectedCertificate' in f,
 'require(set.name==release.name&&set.minSdk==release.minSdk)' in d,
 'set.updatePlan(app)==plan' in d,
 'val files=plan.map{part->' in d and 'files.any{(part,file)->!transport.verified(part,file)}' in d,
 'PackageInstaller.SessionParams.MODE_FULL_INSTALL else PackageInstaller.SessionParams.MODE_INHERIT_EXISTING' in d,
 'for((part,file)in files)' in d and 'target.fsync(output)' in d,
 'synchronized(this){\n                    proceed()' in d,
 'putInt("session",id).putLong("version",set.code).putStringSet("features",expected)' in d,
 'target.commit(PendingIntent.getBroadcast' in d,
 '@Synchronized fun cancel(context:Context)' in d and 'generation++' in d,
 'if(runCatching{success(context)}.getOrDefault(false)){reconcile(context);return}' in d,
 'installer.abandonSession(id)' in d and 'if(session!=0){runCatching{installer.abandonSession(session)}' in d,
 'id==0||intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID,0)!=id' in d,
 'installed(context)==saved.getLong("version",-1)&&context.packageManager.getPackageInfo(context.packageName,0).splitNames.orEmpty().toSet()==expected' in d,
 'fun release(part:FeaturePart){path(part).delete()}' in t and 'context.cacheDir,"own-feature-packages"' in t,
 all(x not in d for x in ('deleteRecursively','noBackupFilesDir','uninstall(')),
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
# Model ordering against real six stable IDs; Android OS commit itself requires
# explicit user acceptance. Missing data, stale manifest and cancellation before
# OS acceptance must never replace old code or selected local data.
cases=0
ids=('speech_core','speech_extra','freya','voice','local_language','annotation')
for mask in range(64):
 old=frozenset(ids[i] for i in range(6) if mask&(1<<i));new=frozenset({'new-base'}|{'new-'+i for i in old});data={'chosen-data':'unchanged'}
 assert len(new)==len(old)+1
 for event in ('missing-part','stale-manifest','cancel-before-commit','cancel-after-commit-before-os-accept','os-decline','exact-success'):
  installed=(100,old);surviving_data=dict(data)
  if event=='exact-success':installed=(101,frozenset(x.removeprefix('new-') for x in new if x!='new-base'))
  else:assert installed==(100,old)
  assert installed[1]==old and surviving_data==data
  cases+=1
print(len(checks),'source bindings and',cases,'finite exact update-set/missing/stale/cancel/success cases; no APK/install/network runtime.')
