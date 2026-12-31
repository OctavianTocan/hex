package android.os;

/** What is left for later never comes by itself: a check does it when it wants to. */
public class Handler {
    public Handler() {}
    public Handler(Looper looper) {}
    public boolean post(Runnable run) { return true; }
    public boolean postDelayed(Runnable run, long delay) { return true; }
    public void removeCallbacks(Runnable run) {}
    public void removeCallbacksAndMessages(Object token) {}
}
