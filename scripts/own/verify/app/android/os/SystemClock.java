package android.os;

/** A clock that only goes on when the checks say so, one for each thread. */
public final class SystemClock {
    private static final ThreadLocal<long[]> NOW = ThreadLocal.withInitial(() -> new long[] {100_000});
    public static void pass(long ms) { NOW.get()[0] += ms; }
    public static long elapsedRealtime() { return NOW.get()[0]; }
    public static long uptimeMillis() { return NOW.get()[0]; }
}
