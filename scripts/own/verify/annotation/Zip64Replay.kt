package ly.anoma.hex.verify

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipFile
import ly.anoma.hex.own.Annotation
import ly.anoma.hex.own.AnnotateExport

/** Exact compiled production writer on a filesystem-only Android adapter;
 * sparse input exercises ZIP64 without a four-GiB disk allocation. */
object Zip64Replay {
    @JvmStatic fun main(args:Array<String>){
        val root=File(args[0]);check(root.isDirectory)
        val source=File(root,"source");check(source.mkdir())
        val context=Context(root)
        val media=File(source,"recording.mp4")
        val n=4_294_967_296L+37
        RandomAccessFile(media,"rw").use{file->file.setLength(n);file.seek(n-1);file.write(42)}
        val sheet=File(source,"contact-sheet.png").apply{writeText("synthetic")}
        File(source,"summary.md").writeText("Synthetic sparse ZIP64 fixture.")
        File(source,"annotation.json").writeText("""{"annotation":{"keyframes":[],"video":"recording.mp4"}}""")
        val annotation=Annotation("zip64-synthetic",0L,0L,"Synthetic fixture.","Synthetic fixture.",emptyList(),sheet,video=true)
        val archive=AnnotateExport.prepare(context,annotation,source)
        check(archive.bytes==archive.file.length() && archive.sha==AnnotateExport.digest(archive.file))
        ZipFile(archive.file).use{zip->check(zip.getEntry("recording.mp4").size==n);check(zip.getEntry("transcript.txt")!=null)}
        val retry=AnnotateExport.prepare(context,annotation,source)
        check(retry==archive)
        println("Actual compiled production ZIP64 writer: uncompressed media=${n}B, archive=${archive.bytes}B, SHA256=${archive.sha}, retry exact.")
    }
}
