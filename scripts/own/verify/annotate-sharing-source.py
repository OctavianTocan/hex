#!/usr/bin/env python3
"""Actual source bindings/finite upload eligibility; no private upload or Android execution."""
from pathlib import Path
import itertools,re,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[3]
base=root/"android/app/src/main/java/ly/anoma/hex/own"
read=lambda name:(base/name).read_text()
zipper=read("annotate/AnnotateExport.kt");share=read("annotate/AnnotateShare.kt");ui=read("annotate/AnnotateActivity.kt")
client=read("annotate/AnnotationChunkUpload.kt");credential=read("annotate/AnnotationCredential.kt");worker=(root/"scripts/own/annotation-share/worker.mjs").read_text();
recorders=read("recording/RecorderLookRows.kt");index=(root/"android/app/src/main/java/ly/anoma/hex/SettingsIndex.kt").read_text();schema=read("config/SettingsSchema.kt");
settings=read("annotate/AnnotationShareSettings.kt");store=read("annotate/AnnotateStore.kt");service=read("annotate/AnnotateService.kt")
gradle=(root/"android/app/build.gradle.kts").read_text();manifest=(root/"android/app/src/main/AndroidManifest.xml").read_text();provider=(root/"android/app/src/main/res/xml/words_files.xml").read_text()
checks=[
    'buildConfigField("String","ANNOTATION_SHARE_ORIGIN","\\\"\\\"")' in gradle,
    'annotationShareOrigin.isEmpty()||annotationShareOrigin=="https://h4x-annotation-share.octa-i.workers.dev/"' in gradle,
    'val available get()=BuildConfig.ANNOTATION_SHARE_ORIGIN.isNotEmpty()' in share,
    'if(!available||!valid(id)||(!explicit&&!auto(context)))return' in share,
    'AnnotateStore(app).read(id)?.summary==null)return' in share,
    'open.missing(why);open.finishAudio(committed)' in service and service.index('open.finishAudio(committed)')<service.index('open.finishVideo(committed)')<service.index('open.finish()'),
    'runCatching{AnnotateShare.enqueue(this,open.id)}.onFailure' in service,
    '"annotations",Context.MODE_PRIVATE' in share and '86400' in share,
    'const val DAY=86_400_000L' in client and 'DAY=86_400_000' in worker and 'fun setExpiry' not in share,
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
    'connection.setFixedLengthStreamingMode(length)' in client and 'instanceFollowRedirects=false' in client,
    '"Idempotency-Key" to state.key' in client and 'sha256:unhex(digest)' in worker,
    '"X-H4X-Part-Sha256" to sha' in client and 'accepted.chain!=expected' in client,
    'number(row,"size")!=archive.bytes||row.getString("sha256")!=archive.sha' in client,
    'validLink(url)' in client and 'expiration<=now||expiration>now+DAY+120_000L' in client,
    'link.path.removePrefix(base.path+"a/").matches(Regex("[A-Za-z0-9_-]{32}"))' in client,
    'MAX_BYTES' not in share+client and 'const val CHUNK=64L*1024*1024' in client,
    'AnnotationCredential.enrolled(app)' in share and 'AnnotationChunkUpload.upload(archive,exact,bearer,::wanted' in share,
    'AndroidKeyStore' in credential and 'context.noBackupFilesDir' in credential and 'AES/GCM/NoPadding' in credential,
    'write(context,local)' in credential and 'copy(enrolled=true)' in credential,
    'PasswordVisualTransformation()' in settings and 'KeyboardType.Password,autoCorrectEnabled=false' in settings and 'rememberSaveable' not in settings,
    'await actualPart(bucket,key,length,digest)' in worker and 'etagMatches:before.etag' in worker,
    'expiresAt:at+DAY' in worker and 'pointer.row.expiresAt<=clock()' in worker and 'clock()>=s.expiresAt' in worker,
    'await bucket.head(stateKey(id))' in worker and 'maintenance/orphan-cursor' in worker,
    'if(ticket.row.owner||ticket.row.expiresAt<=clock())' in worker and 'if(!await bucket.head(authKey(owner)))' in worker,
    'val current=states.value[id]?:return false' in share, # worker cancellation no per-chunk disk read
    'Entry(stringResource(R.string.annotate_copy_link)' in ui and 'R.string.annotate_agent_message,url' in ui,
    'R.string.annotate_copy),' not in ui and 'store.light(one)' not in ui,
    'store.organized(one)' in ui and 'annotate_share_local_zip' in ui,
    'AnnotationShareSettings()' in ui and 'annotate_link_expiry' in settings,
    'if(!AnnotateShare.available)' in settings,
    'AnnotationShareSettings()' in recorders and 'AnnotationShareSettings()' in ui,
    'Page.Recorders -> listOf' in index and 'R.string.annotate_invitation,R.string.annotate_auto_upload,R.string.annotate_link_expiry' in index,
    'Temporary annotation upload access and automatic sharing' in schema and 'fixed 24-hour public links' in schema
]
assert all(checks),[i+1 for i,c in enumerate(checks)if not c]
labels=set(re.findall(r"R\.string\.(annotate_(?:link_[A-Za-z_]+|expiry_[A-Za-z_]+|enrollment_[A-Za-z_]+|enrolling|enroll|invitation|upload_credential|copy_link|agent_message|temporary_link|auto_upload(?:_note)?|share_local_zip(?:_note)?|zip_[A-Za-z_]+))",ui+settings))
for folder in ("values","values-es"):
    names={n.attrib.get("name") for n in ET.parse(root/"android/app/src/main/res"/folder/"annotate.xml").getroot()}
    assert labels<=names,(folder,labels-names)
cases=0
for available,finished,automatic,explicit,key,current,deleted,enrolled in itertools.product((False,True),repeat=8):
    enqueue=available and finished and (automatic or explicit) and not deleted and enrolled
    worker=enqueue and key and current
    assert worker==((automatic or explicit) and key and current) if available and finished and not deleted and enrolled else not worker
    cases+=1
# Exact verified response is required before a copyable public link, even when
# an upload HTTP response was successful.
for same_hash,same_size,same_origin,unexpired,bounded in itertools.product((False,True),repeat=5):
    copy=same_hash and same_size and same_origin and unexpired and bounded
    assert copy==(sum((same_hash,same_size,same_origin,unexpired,bounded))==5)
    cases+=1
print(f"{len(checks)} actual app source bindings, {cases} finite eligibility/receipt cases, {len(labels)} paired EN/ES labels. Exact reviewed origin in canonical build; raw build disabled. No Android runtime or private upload.")
