package ly.anoma.hex.own

import android.content.Context
import android.util.AtomicFile
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONObject

/** One organized, local, retryable ZIP of the actual completed package.
 * No cloud/network or clipboard work occurs here. Never package a partial
 * annotation or unrelated files which happen to be in its directory. */
internal object AnnotateExport {
    data class Archive(val file:File,val bytes:Long,val sha:String)
    private fun root(context:Context)=File(context.filesDir,"annotation-exports")
    private fun valid(id:String)=id.matches(Regex("[A-Za-z0-9._-]{1,128}"))&&!id.contains("..")
    private fun zip(context:Context,id:String)=File(root(context),"$id.zip")
    private fun receipt(context:Context,id:String)=File(root(context),"$id.json")
    private fun hex(bytes:ByteArray)=bytes.joinToString(""){"%02x".format(it)}
    fun digest(file:File):String{
        val hash=MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use{input->
            val buffer=ByteArray(65536)
            while(true){val n=input.read(buffer);if(n<0)break;if(n>0)hash.update(buffer,0,n)}
        }
        return hex(hash.digest())
    }
    private fun safe(folder:File,relative:String):File{
        if(relative.isBlank()||relative.startsWith("/")||relative.contains("..")||relative.contains('\\'))throw IOException("Invalid annotation media path")
        val file=File(folder,relative)
        if(!file.isFile||file.canonicalFile!=file.absoluteFile||!file.canonicalPath.startsWith(folder.canonicalPath+File.separator))
            throw IOException("Annotation media is missing")
        return file
    }
    @Synchronized fun prepare(context:Context,one:Annotation,folder:File,wanted:()->Boolean={true}):Archive{
        if(!valid(one.id)||one.summary==null||!wanted())throw IOException("Annotation is not finished")
        val app=context.applicationContext
        val source=folder.canonicalFile
        val manifest=safe(source,"annotation.json");val summary=safe(source,"summary.md")
        val data=JSONObject(manifest.readText()).getJSONObject("annotation")
        val files=linkedMapOf("annotation.json" to manifest,"summary.md" to summary)
        fun add(relative:String){if(relative.isNotBlank()&&relative!="null")files[relative]=safe(source,relative)}
        add(one.sheet.name)
        val frames=data.getJSONArray("keyframes")
        for(i in 0 until frames.length())add(frames.getJSONObject(i).getString("file"))
        // Actual media named by the existing annotation manifest. A screen-only
        // annotation has no audio, and no slideshow is mislabeled as video.
        add(data.optString("audio",""));add(data.optString("video",""))
        data.optJSONArray("videoParts")?.let{parts->for(i in 0 until parts.length())add(parts.getJSONObject(i).getString("file"))}
        val sourceHint=buildString{
            append(digest(manifest));append(':');append(digest(summary))
            for((name,file)in files){append('\n');append(name);append(':');append(file.length());append(':');append(file.lastModified())}
        }
        val signature=hex(MessageDigest.getInstance("SHA-256").digest(sourceHint.encodeToByteArray()))
        val target=zip(app,one.id);val marker=receipt(app,one.id)
        val old=runCatching{JSONObject(AtomicFile(marker).readFully().decodeToString())}.getOrNull()
        if(old!=null&&old.optString("source")==signature&&target.isFile&&target.length()==old.optLong("bytes")&&
            wanted()&&digest(target)==old.optString("sha"))return Archive(target,target.length(),old.getString("sha"))
        val dir=root(app)
        if(!dir.isDirectory&&!dir.mkdirs()&&!dir.isDirectory)throw IOException("Export directory unavailable")
        val total=files.values.sumOf{it.length()}
        if(dir.usableSpace<total+16_000_000L)throw IOException("Not enough storage for ZIP")
        val part=File(dir,"${one.id}.zip.part")
        try{
            FileOutputStream(part).use{raw->
                ZipOutputStream(BufferedOutputStream(raw,65536)).use{out->
                    out.setLevel(Deflater.BEST_SPEED)
                    val buffer=ByteArray(65536)
                    for((name,file)in files){
                        if(!wanted())throw IOException("Export canceled")
                        out.putNextEntry(ZipEntry(name))
                        file.inputStream().use{input->
                            while(true){if(!wanted())throw IOException("Export canceled");val n=input.read(buffer);if(n<0)break;if(n>0)out.write(buffer,0,n)}
                        }
                        out.closeEntry()
                    }
                    // Convenient transcript for the person/agent, same actual
                    // words already in the completed package manifest.
                    out.putNextEntry(ZipEntry("transcript.txt"));out.write(one.said.encodeToByteArray());out.closeEntry()
                    one.capture?.reason?.takeIf{it.unexpected}?.let{reason->
                        out.putNextEntry(ZipEntry("capture-status.txt"))
                        out.write(("Recording ended: ${reason.wire}\nCaptured duration: ${one.durationMs} ms\n").encodeToByteArray());out.closeEntry()
                    }
                    out.finish();out.flush();raw.fd.sync()
                }
            }
            if(!wanted()||part.length()<=0)throw IOException("Export canceled")
            val sha=digest(part)
            Files.move(part.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            AtomicFile(marker).put(JSONObject().put("source",signature).put("bytes",target.length()).put("sha",sha).toString())
            return Archive(target,target.length(),sha)
        }finally{part.delete()}
    }
    @Synchronized fun delete(context:Context,id:String){
        if(!valid(id))return
        zip(context,id).delete();AtomicFile(receipt(context,id)).delete();File(root(context),"$id.zip.part").delete()
    }
}
