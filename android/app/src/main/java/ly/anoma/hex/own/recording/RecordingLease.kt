package ly.anoma.hex.own

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock

/** A device-local exclusive lease for the three explicit recording services, including the meeting's separate process.
 * Their normal in-keyboard dictation coordination stays independent. A process death releases the OS lock. */
internal class RecordingLease private constructor(private val file:RandomAccessFile,private val lock:FileLock):AutoCloseable {
    override fun close(){runCatching{lock.release()};runCatching{file.close()}}
    companion object {
        fun take(context:Context):RecordingLease?=take(File(context.filesDir,"recording-owner.lock"))
        internal fun take(path:File):RecordingLease? {
            val file=runCatching{RandomAccessFile(path,"rw")}.getOrNull()?:return null
            val lock=runCatching{file.channel.tryLock()}.getOrNull()
            if(lock==null){file.close();return null}
            return RecordingLease(file,lock)
        }
    }
}
