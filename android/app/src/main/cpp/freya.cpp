#include <jni.h>

#include "freya.h"
#include "rusty.h"

// The keyboard's side of freya.h (own/speech/Freya.kt), a library of its own that loads only once that model is chosen.

static std::string text(JNIEnv *env, jbyteArray from) {
    std::string out(from ? env->GetArrayLength(from) : 0, '\0');
    if (!out.empty()) env->GetByteArrayRegion(from, 0, static_cast<jsize>(out.size()), reinterpret_cast<jbyte *>(&out[0]));
    return out;
}

extern "C" JNIEXPORT jlong JNICALL
Java_ly_anoma_hex_own_Freya_00024Native_load(JNIEnv *env, jobject, jbyteArray file, jbyteArray pieces, jbyteArray language) {
    try {
        // Three, because it listens three times, each a little later, and compares.
        return reinterpret_cast<jlong>(
            Freya::open(text(env, file), text(env, pieces), text(env, language), std::clamp(bigCores().count, 1, 3)).release());
    } catch (...) { return 0; }
}

extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_Freya_00024Native_free(JNIEnv *, jobject, jlong model) { delete reinterpret_cast<Freya *>(model); }

extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_Freya_00024Native_abort(JNIEnv *, jobject, jlong job) { Freya::drop(job); }

/** UTF-8, or null when it failed or [job] was dropped. */
extern "C" JNIEXPORT jbyteArray JNICALL
Java_ly_anoma_hex_own_Freya_00024Native_decode(JNIEnv *env, jobject, jlong model, jshortArray samples, jint count, jlong job) {
    try {
        if (!model || !samples || count < 0 || count > env->GetArrayLength(samples)) return nullptr;
        std::vector<jshort> sound(count);
        env->GetShortArrayRegion(samples, 0, count, sound.data());
        if (env->ExceptionCheck()) return nullptr;
        std::vector<float> pcm(count);
        std::transform(sound.begin(), sound.end(), pcm.begin(), [](jshort s) { return s / 32768.0f; });
        const Pinned pinned;
        std::string out;
        if (!reinterpret_cast<Freya *>(model)->write(pcm.data(), pcm.size(), job, out)) return nullptr;
        auto result = env->NewByteArray(static_cast<jsize>(out.size()));
        if (result) env->SetByteArrayRegion(result, 0, static_cast<jsize>(out.size()), reinterpret_cast<const jbyte *>(out.data()));
        return result;
    } catch (...) { return nullptr; }
}
