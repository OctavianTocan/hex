package ly.anoma.hex.updates

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.IOException
import java.security.MessageDigest
import ly.anoma.hex.own.NativeFeature
import ly.anoma.hex.own.NativeFeatures
import org.json.JSONObject

/** Exact same-app/version/signature feature APK set. The legacy full release
 * remains the top-level Release; this separate optional manifest cannot be
 * interpreted as a full package. Android's PackageInstaller, not a private
 * classloader or an extracted .so, is the execution authority. */
internal data class FeaturePart(val split:String,val file:String,val bytes:Long,val sha:String)
internal class FeatureSet private constructor(val packageName:String,val code:Long,val name:String,val certificate:String,
    val minSdk:Int,val base:FeaturePart,val features:Map<NativeFeature,FeaturePart>){
    companion object {
        private val hash=Regex("[a-f0-9]{64}")
        fun read(json:JSONObject,expectedPackage:String,expectedCode:Long,expectedCertificate:String):FeatureSet {
            require(json.getInt("schema")==1&&json.getString("package")==expectedPackage)
            val code=json.getLong("versionCode");require(code==expectedCode&&code>0)
            val cert=json.getString("certificateSha256");require(cert.matches(hash)&&cert==expectedCertificate)
            val min=json.getInt("minSdk");require(min in 29..Build.VERSION.SDK_INT)
            val name=json.getString("versionName");require(name.isNotBlank()&&name.length<=120)
            fun part(one:JSONObject,split:String):FeaturePart {
                require(one.getString("split")==split)
                val file=one.getString("file");val expected=if(split=="base")"hex-$code-starter.apk"else"hex-$code-$split.apk"
                val bytes=one.getLong("size");val sha=one.getString("sha256")
                require(file==expected&&bytes in 1..64_000_000L&&sha.matches(hash))
                return FeaturePart(split,file,bytes,sha)
            }
            val base=part(json.getJSONObject("base"),"base")
            val all=json.getJSONArray("features");require(all.length()==NativeFeature.entries.size)
            val features=LinkedHashMap<NativeFeature,FeaturePart>()
            for(i in 0 until all.length()){
                val one=all.getJSONObject(i);val feature=NativeFeature.entries.singleOrNull{it.split==one.getString("split")}?:error("Unknown feature")
                require(features.put(feature,part(one,feature.split))==null)
            }
            require(features.keys==NativeFeature.entries.toSet())
            total(listOf(base)+features.values)
            return FeatureSet(expectedPackage,code,name,cert,min,base,features)
        }
        private fun total(parts:List<FeaturePart>):Long{
            require(parts.map{it.file}.distinct().size==parts.size&&parts.map{it.sha}.distinct().size==parts.size)
            return parts.sumOf{it.bytes}.also{require(it<=128_000_000L)}
        }
        /** Installed signer identity, never keystore material. Refuse ambiguous
         * signatures rather than treating an unsigned response as truth. */
        fun installedCertificate(context:Context):String {
            val info=context.packageManager.getPackageInfo(context.packageName,PackageManager.GET_SIGNING_CERTIFICATES)
            val signer=info.signingInfo?.apkContentsSigners?.singleOrNull()?:throw IOException("App signing identity unavailable")
            return MessageDigest.getInstance("SHA-256").digest(signer.toByteArray()).joinToString(""){"%02x".format(it)}
        }
    }
    /** Same version and exactly missing explicitly chosen groups. Existing
     * base and all other splits remain under MODE_INHERIT_EXISTING. */
    fun additions(installedCode:Long,installed:Set<NativeFeature>,requested:Set<NativeFeature>):List<FeaturePart>{
        require(installedCode==code&&requested.isNotEmpty())
        return (requested-installed).sortedBy{it.ordinal}.map{features.getValue(it)}
    }
    /** New version atomic replacement. Include all already installed feature
     * groups, never replace the base by itself and strand old-version code. */
    fun update(installedCode:Long,installed:Set<NativeFeature>,requested:Set<NativeFeature> = emptySet()):List<FeaturePart>{
        require(code>installedCode)
        return listOf(base)+(installed+requested).sortedBy{it.ordinal}.map{features.getValue(it)}
    }
    private fun installedGroups(context:Context):Set<NativeFeature>{
        val names=context.packageManager.getPackageInfo(context.packageName,0).splitNames.orEmpty().toSet()
        require(names.all{name->NativeFeature.entries.any{it.split==name}}){"Unknown installed package component; use compatible update"}
        return NativeFeature.entries.filter{it.split in names}.toSet()
    }
    fun additionPlan(context:Context,requested:Set<NativeFeature>):List<FeaturePart>{
        require(NativeFeatures.starter&&context.packageName==packageName&&installedCertificate(context)==certificate)
        val installed=context.packageManager.getPackageInfo(context.packageName,0).longVersionCode
        return additions(installed,installedGroups(context),requested)
    }
    fun updatePlan(context:Context):List<FeaturePart>{
        require(NativeFeatures.starter&&context.packageName==packageName&&installedCertificate(context)==certificate)
        val installed=context.packageManager.getPackageInfo(context.packageName,0).longVersionCode
        return update(installed,installedGroups(context))
    }
    /** Explicit full-to-starter conversion. All native capabilities of the
     * monolithic install are kept in one simultaneous replacement; same-code
     * conversion is not a downgrade and is allowed only with identical name. */
    fun migration(installedCode:Long,installedName:String,monolithic:Boolean):List<FeaturePart>{
        require(monolithic&&code>=installedCode&&(code>installedCode||name==installedName))
        return listOf(base)+NativeFeature.entries.map{features.getValue(it)}
    }
    fun migrationPlan(context:Context):List<FeaturePart>{
        require(!NativeFeatures.starter&&context.packageName==packageName&&installedCertificate(context)==certificate)
        val installed=context.packageManager.getPackageInfo(context.packageName,0)
        return migration(installed.longVersionCode,installed.versionName.orEmpty(),installed.splitNames.isNullOrEmpty())
    }

}
