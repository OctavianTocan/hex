#include <jni.h>

#include <string>

// The app's side of android/annotate (own/annotate/AnnotatePack.kt): the desktop's annotation code, in a library of its own that
// loads only once something was annotated.

extern "C" char *hexannotate_pack(const char *folder, const char *kept, char **why);
extern "C" void hexannotate_free(char *text);

static std::string text(JNIEnv *env, jbyteArray from) {
    std::string out(env->GetArrayLength(from), '\0');
    if (!out.empty()) env->GetByteArrayRegion(from, 0, static_cast<jsize>(out.size()), reinterpret_cast<jbyte *>(&out[0]));
    return out;
}

/** The summary in UTF-8, or null with the reason in the first place of [why]. */
extern "C" JNIEXPORT jbyteArray JNICALL
Java_ly_anoma_hex_own_AnnotatePack_00024Native_pack(JNIEnv *env, jobject, jbyteArray folder, jbyteArray kept, jobjectArray why) {
    const auto bytes = [env](const char *from) {
        const std::string all = from ? from : "";
        auto out = env->NewByteArray(static_cast<jsize>(all.size()));
        if (out) env->SetByteArrayRegion(out, 0, static_cast<jsize>(all.size()), reinterpret_cast<const jbyte *>(all.data()));
        return out;
    };
    char *reason = nullptr;
    char *summary = hexannotate_pack(text(env, folder).c_str(), text(env, kept).c_str(), &reason);
    jbyteArray out = nullptr;
    if (summary) out = bytes(summary);
    else if (auto said = bytes(reason)) env->SetObjectArrayElement(why, 0, said);
    hexannotate_free(summary);
    hexannotate_free(reason);
    return out;
}
