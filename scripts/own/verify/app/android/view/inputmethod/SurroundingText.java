package android.view.inputmethod;

/** The computer's android.jar has no code in it. This holds what Android's own class holds. */
public final class SurroundingText {
    private final CharSequence text;
    private final int start, end, offset;
    public SurroundingText(CharSequence text, int start, int end, int offset) {
        this.text = text; this.start = start; this.end = end; this.offset = offset;
    }
    public CharSequence getText() { return text; }
    public int getSelectionStart() { return start; }
    public int getSelectionEnd() { return end; }
    public int getOffset() { return offset; }
}
