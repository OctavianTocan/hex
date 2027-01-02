package ly.anoma.hex.own

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/** Device-created upload bearer. Never exported, backed up, displayed, or
 * sent anywhere except the exact reviewed upload endpoint. Pending enrollment
 * survives a lost response so the one-use invitation can be retried. */
internal object AnnotationCredential {
    private const val ALIAS="h4x.annotation-upload-v1"
    private val token=Regex("[A-Za-z0-9_-]{43}")
    private data class Local(val bearer:String,val enrolled:Boolean)
    private fun file(context:Context)=AtomicFile(File(context.noBackupFilesDir,"annotation-upload-v1.enc"))
    private fun key():SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (store.getKey(ALIAS,null) as? SecretKey)?.let{return it}
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun read(context:Context):Local?=runCatching{
        val bytes=file(context).readFully()
        require(bytes.size in 30..1024&&bytes[0].toInt()==1)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,bytes.copyOfRange(1,13)))
        cipher.updateAAD(ALIAS.encodeToByteArray())
        val row=JSONObject(cipher.doFinal(bytes.copyOfRange(13,bytes.size)).decodeToString())
        Local(row.getString("bearer").also{require(token.matches(it))},row.getBoolean("enrolled"))
    }.getOrNull()
    private fun write(context:Context,state:Local){
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key());require(cipher.iv.size==12)
        cipher.updateAAD(ALIAS.encodeToByteArray())
        val encrypted=cipher.doFinal(JSONObject().put("bearer",state.bearer).put("enrolled",state.enrolled).toString().encodeToByteArray())
        val target=file(context);val output=target.startWrite()
        try{output.write(byteArrayOf(1)+cipher.iv+encrypted);target.finishWrite(output)}
        catch(error:Exception){target.failWrite(output);throw error}
    }
    @Synchronized fun bearer(context:Context):String?=read(context)?.takeIf{it.enrolled}?.bearer
    @Synchronized fun enrolled(context:Context)=bearer(context)!=null
    @Synchronized fun enroll(context:Context,invite:String):Boolean {
        if(!token.matches(invite))return false
        val local=read(context)?:Local(Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also{SecureRandom().nextBytes(it)}),false)
        write(context,local)
        if(!AnnotationChunkUpload.enroll(invite,local.bearer))return false
        write(context,local.copy(enrolled=true))
        return true
    }
}
