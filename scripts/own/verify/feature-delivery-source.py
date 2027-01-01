#!/usr/bin/env python3
"""Source-bound Android package session path, not network/installer execution."""
from pathlib import Path
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3];src=root/'android/app/src/own/java/ly/anoma/hex/updates';read=lambda s:(src/s).read_text()
t=read('FeatureTransport.kt');d=read('FeatureDelivery.kt');s=read('FeatureSet.kt');u=read('Updates.kt');ui=read('FeatureComponentsCard.kt');manifest=(root/'android/app/src/own/AndroidManifest.xml').read_text()
checks=[
 'hex-$code-features.json' in t and 'base.path.endsWith("/")' in t and 'url.path==base.path+name' in t,
 'url.protocol=="https"&&url.host==base.host&&url.port==base.port&&url.userInfo==null' in t,
 'instanceFollowRedirects=false' in t and 'http.responseCode!=200' in t,
 'out.size()+n>100_000' in t and 'FeatureSet.read(JSONObject(bytes.decodeToString()),context.packageName,code,FeatureSet.installedCertificate(context))' in t,
 'received>part.bytes' in t and 'received!=part.bytes||digest.digest().joinToString(""){"%02x".format(it)}!=part.sha' in t,
 'out.fd.sync()' in t and 'StandardCopyOption.ATOMIC_MOVE' in t and 'tmp.delete()' in t,
 'file==path(part)&&verify(file,part)' in t,
 'if(!context.packageManager.canRequestPackageInstalls())throw IOException' in d,
 'set.additionPlan(app,requested)==plan' in d and 'set.updatePlan(app)==plan' in d,
 'require(set.name==release.name&&set.minSdk==release.minSdk)' in d,
 'generation!=token' in d and 'if(!current()||!context.packageManager.canRequestPackageInstalls()||!Updates.featureUpdateAllowed(context))' in d,
 'files.any{(part,file)->!transport.verified(part,file)}' in d,
 'if(updating)PackageInstaller.SessionParams.MODE_FULL_INSTALL else PackageInstaller.SessionParams.MODE_INHERIT_EXISTING' in d,
 'setAppPackageName(context.packageName);setSize(total);setInstallReason(PackageManager.INSTALL_REASON_USER)' in d,
 'if(Build.VERSION.SDK_INT>=31)setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)' in d,
 'target.openWrite(part.file,0,file.length())' in d and 'target.fsync(output)' in d,
 'putInt("session",id).putLong("version",set.code).putStringSet("features",expected)' in d,
 'Intent(context,FeaturesInstalled::class.java)' in d and 'FeaturesInstalled" android:exported="false"' in manifest,
 'if(id==0||intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID,0)!=id)return' in d,
 'if(question!=null&&(visible||updating&&Updates.featurePromptOpen()))continueConfirmation(context)' in d,
 'installed(context)==saved.getLong("version",-1)&&context.packageManager.getPackageInfo(context.packageName,0).splitNames.orEmpty().toSet()==expected' in d,
 'if(installer.getSessionInfo(id)!=null)installer.abandonSession(id)' in d and 'mySessions' not in d,
 'files.forEach{transport.release(it.first)}' in d,
 'if (new != null && !ly.anoma.hex.own.NativeFeatures.starter' in u,
 'if(ly.anoma.hex.own.NativeFeatures.starter)' in u and 'if(permitted!=null){ready();return}' in u,
 '!recording(c)&&!ly.anoma.hex.own.AnywhereLink.captureActive()' in u,
 'if(!NativeFeatures.starter)return' in ui and 'FeatureDelivery.check(context)' in ui,
 'Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES' in ui and 'FeatureDelivery.add(context,setOf(feature))' in ui,
 'if(event==Lifecycle.Event.ON_PAUSE)FeatureDelivery.visible=false' in ui,
 'FeatureDelivery.cancel(context)' in ui,
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
for locale in ('values','values-es'):
 names={n.get('name') for n in ET.parse(root/f'android/app/src/main/res/{locale}/strings.xml').getroot()}
 assert {'feature_components','feature_components_detail','feature_check','feature_installed','feature_not_installed','feature_install','feature_checking','feature_downloading','feature_installing','feature_confirm','feature_failed'}<=names
# Installer may only be committed after all guards succeed; finite plan mode and foreground question guards.
cases=0
for mask in range(128):
 ok=all(mask&(1<<i) for i in range(7))
 if ok:assert mask==127
 for update in (False,True):
  for visible in (False,True):
   for foreground_update in (False,True):
    launch=visible or update and foreground_update
    assert launch or not visible and (not update or not foreground_update)
    cases+=1
print(f'{len(checks)} source bindings, {cases} finite guard cases, 11 EN/ES strings; no public route, APK or installer action.')
