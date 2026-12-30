#include <jni.h>

#include <algorithm>
#include <cmath>
#include <vector>

#include "voice.h"
#include "voiceprint.h"

// The keyboard's side of voice.h (own/speech/Voices.kt) and voiceprint.h (own/meeting/MeetingVoices.kt).

static std::string text(JNIEnv *env, jbyteArray from) {
    std::string out;
    if (!from) return out;
    out.resize(env->GetArrayLength(from));
    if (!out.empty()) env->GetByteArrayRegion(from, 0, static_cast<jsize>(out.size()), reinterpret_cast<jbyte *>(&out[0]));
    return out;
}

extern "C" JNIEXPORT jlong JNICALL
Java_ly_anoma_hex_own_Voices_00024Native_open(JNIEnv *env, jobject, jbyteArray file, jbyteArray family, jbyteArray language, jint threads) {
    try {
        // Some of what the engine logs is the text itself.
        audiocpp_log_set([](audiocpp_log_level, const char *, void *) {}, nullptr);
        return reinterpret_cast<jlong>(
            Voice::open(text(env, file), text(env, family), text(env, language), std::clamp<int>(threads, 1, 4)).release());
    } catch (...) { return 0; }
}

extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_Voices_00024Native_free(JNIEnv *, jobject, jlong voice) {
    try { delete reinterpret_cast<Voice *>(voice); } catch (...) {}
}

/** 0 when all of it was said, 1 when [to] stopped it, 2 when it failed. [to] gets 16-bit sound as soon as there is some. */
extern "C" JNIEXPORT jint JNICALL
Java_ly_anoma_hex_own_Voices_00024Native_say(JNIEnv *env, jobject, jlong voice, jbyteArray words, jbyteArray language, jbyteArray speaker,
                                             jbyteArray file, jfloat speed, jobject to) {
    try {
        const jmethodID give = env->GetMethodID(env->GetObjectClass(to), "sound", "([SI)Z");
        if (!give) return Voice::Failed;
        std::vector<jshort> made;
        return reinterpret_cast<Voice *>(voice)->say(
            text(env, words), text(env, language), text(env, speaker), text(env, file), speed,
            [&](const float *samples, size_t count, int rate) {
                made.resize(count);
                for (size_t i = 0; i < count; ++i)
                    made[i] = static_cast<jshort>(std::lround(std::clamp(std::isfinite(samples[i]) ? samples[i] : 0.f, -1.f, 1.f) * 32767.f));
                jshortArray sound = env->NewShortArray(static_cast<jsize>(count));
                if (!sound) return false;
                env->SetShortArrayRegion(sound, 0, static_cast<jsize>(count), made.data());
                const bool on = env->CallBooleanMethod(to, give, sound, static_cast<jint>(rate));
                env->DeleteLocalRef(sound);
                return on && !env->ExceptionCheck();
            });
    } catch (...) { return Voice::Failed; }
}

extern "C" JNIEXPORT jlong JNICALL
Java_ly_anoma_hex_own_MeetingVoices_00024Native_open(JNIEnv *env, jobject, jbyteArray file, jint threads) {
    try {
        audiocpp_log_set([](audiocpp_log_level, const char *, void *) {}, nullptr);
        return reinterpret_cast<jlong>(Voiceprint::open(text(env, file), std::clamp<int>(threads, 1, 4)).release());
    } catch (...) { return 0; }
}

extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_MeetingVoices_00024Native_free(JNIEnv *, jobject, jlong prints) {
    try { delete reinterpret_cast<Voiceprint *>(prints); } catch (...) {}
}

/** Null when there was too little to go by, or it failed. */
extern "C" JNIEXPORT jfloatArray JNICALL
Java_ly_anoma_hex_own_MeetingVoices_00024Native_of(JNIEnv *env, jobject, jlong prints, jshortArray pcm) {
    try {
        std::vector<jshort> sound(env->GetArrayLength(pcm));
        env->GetShortArrayRegion(pcm, 0, static_cast<jsize>(sound.size()), sound.data());
        std::vector<float> samples(sound.size());
        for (size_t i = 0; i < sound.size(); ++i) samples[i] = sound[i] / 32768.f;
        const auto made = reinterpret_cast<Voiceprint *>(prints)->of(samples.data(), samples.size());
        if (made.empty()) return nullptr;
        jfloatArray out = env->NewFloatArray(static_cast<jsize>(made.size()));
        if (out) env->SetFloatArrayRegion(out, 0, static_cast<jsize>(made.size()), made.data());
        return out;
    } catch (...) { return nullptr; }
}
