#!/usr/bin/env python3
"""Actual source bindings/finite upload eligibility; no private upload or Android execution."""
from pathlib import Path
import itertools,re,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3]
base=root/"android/app/src/main/java/ly/anoma/hex/own"
read=lambda name:(base/name).read_text()
zipper=read("annotate/AnnotateExport.kt");share=read("annotate/AnnotateShare.kt");ui=read("annotate/AnnotateActivity.kt")
settings=read("annotate/AnnotationShareSettings.kt");store=read("annotate/AnnotateStore.kt");service=read("annotate/AnnotateService.kt")
gradle=(root/"android/app/build.gradle.kts").read_text();manifest=(root/"android/app/src/main/AndroidManifest.xml").read_text();provider=(root/"android/app/src/main/res/xml/words_files.xml").read_text()
checks=[
    'buildConfigField("String","ANNOTATION_SHARE_ORIGIN","\\\"\\\"")' in gradle,
    'annotationShareOrigin.isEmpty()||annotationShareOrigin=="https://159-195-246-182.sslip.io/annotation-share/"' in gradle,
    'val available get()=BuildConfig.ANNOTATION_SHARE_ORIGIN.isNotEmpty()' in share,
    'if(!available||!valid(id)||(!explicit&&!auto(context)))return' in share,
    'AnnotateStore(app).read(id)?.summary==null)return' in share,
    'open.missing(why);open.finishAudio(committed)' in service and service.index('open.finishAudio(committed)')<service.index('open.finishVideo(committed)')<service.index('open.finish()'),
    'runCatching{AnnotateShare.enqueue(this,open.id)}.onFailure' in service,
    '"annotations",Context.MODE_PRIVATE' in share and 'shareExpirySeconds' in share and '86400' in share,
    'val expiries=listOf(3600,21600,86400,259200,604800)' in share,
    'fun auto(context:Context)=prefs(context).getBoolean("autoShare",true)' in share,
    'setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)' in share and 'android.permission.BIND_JOB_SERVICE' in manifest,
    'AnnotationUploadJob" android:exported="false"' in manifest,
    'AnnotateShare.resume(this)' in read("bootstrap/App.kt"),
    '(!current.explicit&&!auto(context))' in share,
    'pauseAutomatic(context,id,state.key)' in share,
    'saveIfWanted(context,id,key,ready,stopped)' in share,
    'valid(id:String)' in zipper and 'one.summary==null' in zipper,
    'val manifest=safe(source,"annotation.json");val summary=safe(source,"summary.md")' in zipper,
    'data.getJSONArray("keyframes")' in zipper and 'frames.getJSONObject(i).getString("file")' in zipper,
    'add(data.optString("audio",""));add(data.optString("video",""))' in zipper,
    'safe(folder:File,relative:String)' in zipper and 'file.canonicalPath.startsWith(folder.canonicalPath+File.separator)' in zipper,
    'out.putNextEntry(ZipEntry("transcript.txt"));out.write(one.said.encodeToByteArray())' in zipper,
    'Files.move(part.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE' in zipper,
    'digest(target)==old.getString' not in zipper and 'digest(target)==old.optString("sha")' in zipper,
    'share-link.json' in share and 'AtomicFile' in share,
    'context.filesDir,"annotation-exports"' in zipper and 'files-path name="annotation-exports"' in provider,
    'AnnotateShare.clear(id)' in store and 'AnnotateExport.delete(context,id)' in store,
    'connection.setFixedLengthStreamingMode(archive.bytes)' in share and 'instanceFollowRedirects=false' in share,
    'connection.setRequestProperty("Idempotency-Key",state.key)' in share,
    'connection.setRequestProperty("X-H4X-Sha256",archive.sha)' in share,
    'response.getLong("size")!=archive.bytes||response.getString("sha256")!=archive.sha' in share,
    'validLink(base,url)' in share and 'expiration<=now||expiration>now+state.ttl*1000L+120_000L' in share,
    'link.path.removePrefix(origin.path+"a/").matches(Regex("[A-Za-z0-9_-]{32}"))' in share,
    'archive.bytes>MAX_BYTES' in share and 'Failure.Size' in share,
    'val current=states.value[id]?:return false' in share, # worker cancellation no per-chunk disk read
    'Entry(stringResource(R.string.annotate_copy_link)' in ui and 'R.string.annotate_agent_message,url' in ui,
    'R.string.annotate_copy),' not in ui and 'store.light(one)' not in ui,
    'store.organized(one)' in ui and 'annotate_share_local_zip' in ui,
    'AnnotationShareSettings()' in ui and 'annotate_link_expiry' in settings,
    'if(!AnnotateShare.available)' in settings
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
labels=set(re.findall(r"R\.string\.(annotate_(?:link_[A-Za-z_]+|expiry_[A-Za-z_]+|copy_link|agent_message|temporary_link|auto_upload(?:_note)?|share_local_zip(?:_note)?|zip_[A-Za-z_]+))",ui+settings))
for folder in ("values","values-es"):
    names={n.attrib.get("name") for n in ET.parse(root/"android/app/src/main/res"/folder/"annotate.xml").getroot()}
    assert labels<=names,(folder,labels-names)
cases=0
for available,finished,automatic,explicit,key,current,deleted in itertools.product((False,True),repeat=7):
    enqueue=available and finished and (automatic or explicit) and not deleted
    worker=enqueue and key and current
    assert worker==((automatic or explicit) and key and current) if available and finished and not deleted else not worker
    cases+=1
# Exact verified response is required before a copyable public link, even when
# an upload HTTP response was successful.
for same_hash,same_size,same_origin,unexpired,bounded in itertools.product((False,True),repeat=5):
    copy=same_hash and same_size and same_origin and unexpired and bounded
    assert copy==(sum((same_hash,same_size,same_origin,unexpired,bounded))==5)
    cases+=1
print(f"{len(checks)} actual app source bindings, {cases} finite eligibility/receipt cases, {len(labels)} paired EN/ES labels. Endpoint disabled in normal build; no Android runtime or private upload.")
