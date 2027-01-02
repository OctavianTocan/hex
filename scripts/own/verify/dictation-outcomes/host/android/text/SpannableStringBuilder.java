package android.text;

/**
 * JVM adapter only for the existing synthetic Field's unstyled (flags=0) API29 window.
 * Actual Android uses its own SpannableStringBuilder, including style spans. This class
 * is not in the app or APK and deliberately does not emulate styled text.
 */
public final class SpannableStringBuilder implements CharSequence, Appendable {
    private final StringBuilder text = new StringBuilder();
    public SpannableStringBuilder() {}
    @Override public SpannableStringBuilder append(CharSequence value) { text.append(value); return this; }
    @Override public SpannableStringBuilder append(CharSequence value,int start,int end) { text.append(value,start,end); return this; }
    @Override public SpannableStringBuilder append(char value) { text.append(value); return this; }
    @Override public int length() { return text.length(); }
    @Override public char charAt(int index) { return text.charAt(index); }
    @Override public CharSequence subSequence(int start,int end) { return text.subSequence(start,end); }
    @Override public String toString() { return text.toString(); }
}
