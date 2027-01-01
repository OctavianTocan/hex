package ly.anoma.hex.updates

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import ly.anoma.hex.R
import org.json.JSONObject

/** Dedicated immutable versioned package-set endpoint. Not deployed yet;
 * the normal legacy update route is untouched. Only a starter's explicit
 * component/update action calls this. No model or raw executable URL exists. */
internal class FeatureTransport(private val context:Context){
    private val base=URL(context.getString(R.string.own_update_server))
    private fun open(name:String):HttpsURLConnection{
        require(name.matches(Regex("hex-[0-9]+-(?:features\\.json|[a-z_]+\\.apk)")))
        val url=URL(base,name)
        require(base.path.endsWith("/")&&url.protocol=="https"&&url.host==base.host&&url.port==base.port&&url.userInfo==null&&url.path==base.path+name)
        return (url.openConnection() as HttpsURLConnection).apply{
            instanceFollowRedirects=false;connectTimeout=10_000;readTimeout=45_000;useCaches=false
            setRequestProperty("User-Agent","H4XPackageInstaller/1");setRequestProperty("Accept-Encoding","identity")
        }
    }
    fun manifest(code:Long,publication:StarterPublication?=null):FeatureSet {
        val filename="hex-$code-features.json"
        require(publication==null||publication.file==filename)
        val http=open(filename)
        try{
            if(http.responseCode!=200)throw IOException("Component manifest not available")
            val bytes=http.inputStream.use{from->
                val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
                while(true){val n=from.read(buffer);if(n<0)break;if(n==0)continue
                    if(out.size()+n>100_000)throw IOException("Component manifest too large");out.write(buffer,0,n)}
                out.toByteArray()
            }
            if(bytes.size>100_000)throw IOException("Component manifest too large")
            if(publication!=null&&(bytes.size.toLong()!=publication.bytes||MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}!=publication.sha))throw IOException("Component manifest checksum mismatch")
            return FeatureSet.read(JSONObject(bytes.decodeToString()),context.packageName,code,FeatureSet.installedCertificate(context))
        }finally{http.disconnect()}
    }
    internal fun cacheKey(part:FeaturePart)=part.sha+"-"+part.file
    private fun path(part:FeaturePart)=File(File(context.cacheDir,"own-feature-packages"),cacheKey(part))
    private fun verify(file:File,part:FeaturePart):Boolean{
        if(!file.isFile||file.length()!=part.bytes)return false
        val digest=MessageDigest.getInstance("SHA-256");val buffer=ByteArray(65536)
        file.inputStream().use{from->while(true){val n=from.read(buffer);if(n<0)break;if(n>0)digest.update(buffer,0,n)}}
        return digest.digest().joinToString(""){"%02x".format(it)}==part.sha
    }
    fun missingBytes(parts:List<FeaturePart>)=parts.filterNot{verify(path(it),it)}.sumOf{it.bytes}
    fun download(part:FeaturePart,progress:(Long)->Unit,proceed:()->Unit):File {
        val to=path(part)
        if(verify(to,part)){progress(part.bytes);return to}
        val directory=to.parentFile?:throw IOException("Component cache unavailable")
        if(!directory.isDirectory&&!directory.mkdirs()||directory.usableSpace<part.bytes+8_000_000L)throw IOException("Not enough storage for component")
        // One content-addressed partial. A process killed mid-transfer
        // cannot turn its partial into a verified file or accumulate retries.
        val tmp=File(directory,part.sha+"-"+part.file+".part")
        try{
            proceed()
            val http=open(part.file)
            try{
                if(http.responseCode!=200)throw IOException("Component package not available")
                val digest=MessageDigest.getInstance("SHA-256");val buffer=ByteArray(65536);var received=0L
                http.inputStream.use{from->FileOutputStream(tmp).use{out->
                    while(true){proceed();val n=from.read(buffer);if(n<0)break;if(n==0)continue;received+=n
                        if(received>part.bytes)throw IOException("Component package too long")
                        digest.update(buffer,0,n);out.write(buffer,0,n);progress(received)
                    }
                    out.fd.sync()
                }}
                if(received!=part.bytes||digest.digest().joinToString(""){"%02x".format(it)}!=part.sha)throw IOException("Component package checksum mismatch")
            }finally{http.disconnect()}
            proceed();Files.move(tmp.toPath(),to.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            return to
        }finally{tmp.delete()}
    }
    fun verified(part:FeaturePart,file:File)=file==path(part)&&verify(file,part)
    /** Only names bound to this exact verified committed session. Canceled
     * or failed installs retain their verified files for a no-repeat retry. */
    fun releaseOwned(keys:Set<String>){
        val directory=File(context.cacheDir,"own-feature-packages")
        keys.filter{it.matches(Regex("[a-f0-9]{64}-hex-[0-9]+-[a-z_]+\\.apk"))}.forEach{key->File(directory,key).delete()}
    }
}
