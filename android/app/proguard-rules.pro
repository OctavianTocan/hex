# libhexspeech and libhexenglish resolve these classes and methods by their JNI names.
-keep class ly.anoma.hex.speech.Whisper {
    native <methods>;
}
-keep class ly.anoma.hex.speech.Parakeet {
    native <methods>;
}

# libhexvoice gives its sound to this by name (voices.cpp). Nothing in Kotlin calls it, so it would be taken out.
-keep interface ly.anoma.hex.own.Voices$Sound {
    boolean sound(short[], int);
}

# Drop diagnostic calls from managed release code, including dependencies.
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int) return false;
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
    public static int println(...);
}
