package android.content;
import java.io.File;
/** Host-only filesystem adapter; Android's actual Context is not exercised. */
public class Context {
    private final File files;
    public Context(File files) { this.files=files; }
    public Context getApplicationContext() { return this; }
    public File getFilesDir() { return files; }
}
