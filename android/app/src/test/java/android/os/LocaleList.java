package android.os;

import java.util.Locale;

/** The test computer's android.jar has no code in it. This stands in for the phone's list of languages. */
public final class LocaleList {
    private final Locale[] locales;
    public LocaleList(Locale... locales) { this.locales = locales; }
    public static LocaleList getDefault() { return new LocaleList(Locale.US); }
    public int size() { return locales.length; }
    public Locale get(int index) { return index >= 0 && index < locales.length ? locales[index] : null; }
}
