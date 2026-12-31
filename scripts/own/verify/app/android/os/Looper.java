package android.os;

/** The one of the thread that runs the check. */
public class Looper {
    private static final Looper MAIN = new Looper();
    private final Thread thread = Thread.currentThread();
    public static Looper getMainLooper() { return MAIN; }
    public static Looper myLooper() { return Thread.currentThread() == MAIN.thread ? MAIN : null; }
    public Thread getThread() { return thread; }
}
