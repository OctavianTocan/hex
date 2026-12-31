package android.os;

/** The computer's android.jar has no code in it. The checks choose which Android this is. */
public class Build {
    public static final String MANUFACTURER = "", MODEL = "", DEVICE = "", BRAND = "", HARDWARE = "", PRODUCT = "", FINGERPRINT = "";
    public static class VERSION {
        public static int SDK_INT = 36;
        public static final String RELEASE = "16", CODENAME = "REL";
    }
}
