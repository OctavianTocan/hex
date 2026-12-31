package android.graphics;

/** Android's own arithmetic on a colour's number. */
public class Color {
    public static final int BLACK = 0xFF000000, WHITE = 0xFFFFFFFF, TRANSPARENT = 0, RED = 0xFFFF0000;
    public static int alpha(int color) { return color >>> 24; }
    public static int red(int color) { return (color >> 16) & 0xFF; }
    public static int green(int color) { return (color >> 8) & 0xFF; }
    public static int blue(int color) { return color & 0xFF; }
    public static int rgb(int red, int green, int blue) { return 0xff000000 | (red << 16) | (green << 8) | blue; }
    public static int argb(int alpha, int red, int green, int blue) { return (alpha << 24) | (red << 16) | (green << 8) | blue; }
    public static int parseColor(String text) {
        long color = Long.parseLong(text.substring(1), 16);
        if (text.length() == 7) color |= 0xff000000L; else if (text.length() != 9) throw new IllegalArgumentException("Unknown color");
        return (int) color;
    }
}
