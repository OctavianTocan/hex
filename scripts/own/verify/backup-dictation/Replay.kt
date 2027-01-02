package ly.anoma.hex.verify

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.content.res.AssetManager
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.Executor
import ly.anoma.hex.own.Models as DictationModels
import ly.anoma.hex.own.*
import ly.anoma.hex.speech.*
import ly.anoma.hex.speech.Heard

/** Real compiled catalog, preference/file ownership and decoder transaction paths.
 * A synthetic recognizer checks the actual sample input; no microphone, native model weights or network. */
object BackupDictationReplay {
    private class StoragePhone(assets: File, private val disk:File):ContextWrapper(null){
        private val prefs=HashMap<String,Memory>()
        private val inside=AssetManager(assets)
        override fun getApplicationContext():Context=this
        override fun getAssets()=inside
        override fun getString(id:Int)="text $id"
        override fun getSharedPreferences(name:String,mode:Int):SharedPreferences=prefs.getOrPut(name){Memory()}
        override fun getNoBackupFilesDir()=disk
        override fun getMainExecutor()=Executor{it.run()}
        @Suppress("UNCHECKED_CAST") override fun <T> getSystemService(type:Class<T>):T=(if(type==ConnectivityManager::class.java)ConnectivityManager()else null) as T
    }
    @JvmStatic fun main(args:Array<String>){
        val assets=File(args[0]);val disk=File(args[1])
        check(disk.isDirectory&&disk.list().orEmpty().isEmpty())
        val phone=StoragePhone(assets,disk)
        var checks=0
        fun witness(value:Boolean){check(value);checks++}
        val es=DictationLanguage.Spanish;val en=DictationLanguage.English
        val primary="CohereTranscribe2";val backup="CohereTranscribe2Nano";val other="CohereTranscribe2NanoSmall"
        val byId=DictationModels.all(phone).associateBy{it.id}
        witness(listOf(primary,backup,other).all{byId.getValue(it).writes(es)&&byId.getValue(it).writes(en)})
        val original=SpeechOptions(Style.Verbatim,es,false,false,modelId=primary,
            candidates=listOf(es,en),automaticLanguage=true,backupModelId=backup)
        val plain=original.copy(backupModelId="")
        witness(DictationModels.backupSelection(phone)==""&&DictationModels.backupOptions(plain)==null)
        witness(DictationModels.backupOptions(original.copy(backupModelId=primary))==null)
        witness(DictationModels.backupOptions(original.copy(modelId="",backupModelId=DictationModels.AUTOMATIC_BACKUP))==null)
        val auto=checkNotNull(DictationModels.backupOptions(original.copy(backupModelId=DictationModels.AUTOMATIC_BACKUP)))
        witness(auto.modelId==""&&auto.candidates==original.candidates&&auto.backupModelId=="")
        val alternate=checkNotNull(DictationModels.backupOptions(original))
        witness(alternate.modelId==backup&&alternate.candidates==listOf(es,en)&&alternate.spoken==es&&alternate.backupModelId=="")
        val resolvedPrimary=checkNotNull(byId.getValue(primary).forSpeech(original))
        val resolvedBackup=checkNotNull(byId.getValue(backup).forSpeech(alternate))
        witness(resolvedPrimary.candidates==listOf(es)&&resolvedBackup.candidates==listOf(es))
        // Exact synthetic sparse placeholders exercise real installed-length/ownership checks.
        // No real weight is copied, acquired or opened; all files are under the disposable fixture.
        val files=(listOf(primary,backup,other).flatMap{Task.Dictation.needs(phone,it)}).toSet()
        check(files.isNotEmpty())
        try{
            files.forEach{store->RandomAccessFile(File(disk,store.fileName),"rw").use{it.setLength(store.size)}}
            witness(files.all{it.installed(phone)!=null})
            DictationModels.choose(phone,primary)
            OneModel.take(phone,Task.BackupDictation,backup)
            witness(DictationModels.selection(phone)==primary&&DictationModels.backupSelection(phone)==backup)
            witness(OneModel.next(phone,Task.BackupDictation)==null)
            val backupFile=byId.getValue(backup).store
            witness(OneModel.usedByOther(phone,Task.Dictation,backupFile))
            val lease=SpeechModel.protectCapture()
            try{
                OneModel.take(phone,Task.Dictation,other)
                witness(DictationModels.selection(phone)==other&&byId.getValue(primary).store.installed(phone)!=null)
                witness(backupFile.installed(phone)!=null&&Task.Dictation.busy)
            }finally{lease.close()}
            OneModel.arrived(phone)
            witness(backupFile.installed(phone)!=null&&byId.getValue(other).store.installed(phone)!=null)
            OneModel.take(phone,Task.BackupDictation,"")
            witness(DictationModels.backupSelection(phone)==""&&backupFile.installed(phone)!=null&&DictationModels.selection(phone)==other)
        }finally{files.forEach{it.deleteIn(disk)}}
        witness(disk.list().orEmpty().isEmpty())
        val samples=ShortArray(48_000){(it*31%2000-1000).toShort()}
        val intact=samples.copyOf()
        val window=FinishWindow(2300,42_999)
        val expected=window.audio(samples)
        val tail=FinishWindow(21_000,42_999).audio(samples)
        var primaryCalls=0;var backupCalls=0
        val refusal=SpeechUnavailable("synthetic decoder refusal")
        val recognizer=object:Recognizer{
            override fun decode(pcm:ShortArray,count:Int,options:SpeechOptions,job:Long):Heard{
                if(options.modelId==primary){
                    primaryCalls++;witness(count==pcm.size&&pcm.contentEquals(if(primaryCalls==1)tail else expected))
                    throw refusal
                }
                backupCalls++
                witness(options.modelId==backup&&count==expected.size&&pcm.contentEquals(expected))
                return Heard("fresh full result")
            }
        }
        val ticket=CaptureTicket(resolvedPrimary,7,null,null,true,null,CaptureBackup(alternate))
        ticket.signal.stop();ticket.finalWindow=window
        ticket.prefix=Heard("obsolete primary prefix");ticket.origin=window.from;ticket.settled=21000
        val decoder=CaptureDecoder(Phone(assets),recognizer,Executor{error("unexpected preview")},Later(),{false},{true},{_,_->error("unexpected partial")})
        witness(runCatching{decoder.finalResult(ticket,samples,window)}.exceptionOrNull()===refusal&&primaryCalls==2)
        ticket.preview=PreparedPreview(window,PreparedSpeech(Heard("old"),resolvedPrimary,"old"),null)
        witness(ticket.backup.claim(primary)==alternate&&!ticket.backup.pending&&ticket.backup.claim(primary)==null)
        witness(ticket.useBackup(resolvedBackup)&&ticket.backup.used&&ticket.activeOptions.modelId==backup)
        witness(ticket.prefix==null&&ticket.preview==null&&ticket.settled==-1&&ticket.origin==-1)
        val ready=checkNotNull(decoder.finalResult(ticket,samples,window))
        witness(ready.text=="fresh full result"&&backupCalls==1&&samples.contentEquals(intact))
        witness(ticket.backup.claim(backup)==null&&!ticket.useBackup(resolvedBackup))
        val canceled=CaptureTicket(resolvedPrimary,8,null,null,false,null,CaptureBackup(alternate))
        witness(canceled.backup.claim(primary)!=null)
        canceled.cancelled=true
        witness(!canceled.useBackup(resolvedBackup)&&canceled.backup.claim(primary)==null&&canceled.finish)
        val already=CaptureBackup(alternate,initiallyUsing=true,initialReason="primary unavailable")
        witness(already.used&&!already.pending&&already.claim(primary)==null&&!already.activate())
        println("Actual compiled backup dictation ownership/decoder replay: $checks witnesses; None preserved, explicit independent pin/Automatic, retained primary and backup, canceled/no repeat, old tail+prefix discarded, exact ${expected.size} sample final window handed once to selected backup. Synthetic recognizer and sparse installed-length witnesses, no native ASR/Android capture proof.")
    }
}
