package android.util;
import java.io.*;
import java.nio.file.*;
/** Host-only stand-in for Android AtomicFile, used to exercise the production habits serialization and reload. */
public final class AtomicFile {
    private final File base, next;
    public AtomicFile(File base){this.base=base;this.next=new File(base.getPath()+".new");}
    public File getBaseFile(){return base;}
    public byte[] readFully() throws IOException{return Files.readAllBytes(base.toPath());}
    public void delete(){base.delete();next.delete();}
    public FileInputStream openRead() throws IOException{return new FileInputStream(base);}
    public FileOutputStream startWrite() throws IOException{return new FileOutputStream(next);}
    public void finishWrite(FileOutputStream stream) throws IOException{stream.getFD().sync();stream.close();Files.move(next.toPath(),base.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
    public void failWrite(FileOutputStream stream) throws IOException{stream.close();Files.deleteIfExists(next.toPath());}
}
