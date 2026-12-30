#include <jni.h>

#include <algorithm>
#include <atomic>
#include <memory>
#include <new>
#include <string>
#include <vector>

#include "transcribe.h"
#include "transcribe/diarize.h"

// The Mac app's models on the phone's processor, through the same transcribe.cpp as hexenglish.cpp. Beside that file
// this one takes a language, and works for every family of models.

static std::atomic<jlong> dropped{0};

static std::string text(JNIEnv *env, jstring from) {
    std::string out;
    if (!from) return out;
    if (const char *chars = env->GetStringUTFChars(from, nullptr)) { out = chars; env->ReleaseStringUTFChars(from, chars); }
    return out;
}

// A Kotlin list as the library wants one.
struct Texts {
    std::vector<std::string> all;
    std::vector<const char *> each;
    Texts(JNIEnv *env, jobjectArray from) {
        for (jsize i = 0, n = from ? env->GetArrayLength(from) : 0; i < n; ++i) {
            auto one = static_cast<jstring>(env->GetObjectArrayElement(from, i));
            all.push_back(text(env, one));
            env->DeleteLocalRef(one);
        }
        for (const auto &one : all) each.push_back(one.c_str());
    }
    const char *const *data() const { return each.empty() ? nullptr : each.data(); }
    int32_t size() const { return static_cast<int32_t>(each.size()); }
};

extern "C" JNIEXPORT jlong JNICALL
Java_ly_anoma_hex_own_OwnSpeech_00024Native_load(JNIEnv *env, jobject, jstring file, jint threads) {
    try {
        // Some of what transcribe.cpp logs names words it heard.
        transcribe_log_set([](transcribe_log_level, const char *, void *) {}, nullptr);
        transcribe_model_load_params load;
        transcribe_model_load_params_init(&load);
        load.backend = TRANSCRIBE_BACKEND_CPU;
        transcribe_session_params options;
        transcribe_session_params_init(&options);
        options.n_threads = std::clamp<int>(threads, 1, 4);
        transcribe_session *session = nullptr;
        const auto status = transcribe_open(text(env, file).c_str(), &load, &options, &session);
        // Only return small, stable failure codes across JNI. Never expose
        // engine logs or misclassify unsupported weights as memory pressure.
        if (status == TRANSCRIBE_OK) return reinterpret_cast<jlong>(session);
        if (status == TRANSCRIBE_ERR_UNSUPPORTED_ARCH || status == TRANSCRIBE_ERR_UNSUPPORTED_VARIANT) return -1;
        if (status == TRANSCRIBE_ERR_OOM) return -2;
        if (status == TRANSCRIBE_ERR_GGUF || status == TRANSCRIBE_ERR_FILE_NOT_FOUND) return -3;
        return 0;
    } catch (const std::bad_alloc &) {
        return -2;
    } catch (...) { return 0; }
}

extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_OwnSpeech_00024Native_free(JNIEnv *, jobject, jlong session) {
    try { transcribe_close(reinterpret_cast<transcribe_session *>(session)); } catch (...) {}
}

extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_OwnSpeech_00024Native_abort(JNIEnv *, jobject, jlong job) { dropped.store(job); }

extern "C" JNIEXPORT jbyteArray JNICALL
Java_ly_anoma_hex_own_OwnSpeech_00024Native_decode(JNIEnv *env, jobject, jlong handle, jshortArray samples, jint count,
                                                   jstring language, jobjectArray among, jobjectArray vocabulary, jlong job) {
    try {
        auto session = reinterpret_cast<transcribe_session *>(handle);
        if (!session || !samples || count < 1 || count > env->GetArrayLength(samples)) return nullptr;
        std::vector<jshort> sound(count);
        env->GetShortArrayRegion(samples, 0, count, sound.data());
        if (env->ExceptionCheck()) return nullptr;
        std::vector<float> pcm(count);
        std::transform(sound.begin(), sound.end(), pcm.begin(), [](jshort s) { return s / 32768.0f; });
        const Texts words(env, vocabulary), languages(env, among);
        const std::string spoken = text(env, language);
        transcribe_run_params params;
        transcribe_run_params_init(&params);
        params.language = spoken.empty() ? nullptr : spoken.c_str();
        params.vocabulary = words.data();
        params.n_vocabulary = words.size();
        // Only looked at without a language.
        params.allowed_languages = languages.data();
        params.n_allowed_languages = languages.size();
        struct Guard {
            transcribe_session *s;
            ~Guard() { transcribe_set_abort_callback(s, nullptr, nullptr); }
        } guard{session};
        transcribe_set_abort_callback(session, [](void *mine) { return dropped.load() == *static_cast<const jlong *>(mine); }, &job);
        if (transcribe_run(session, pcm.data(), count, &params) != TRANSCRIBE_OK) return nullptr;
        const char *heard = transcribe_full_text(session);
        if (!heard) return nullptr;
        // Bytes, as JNI's own UTF-8 isn't the standard one.
        const auto size = static_cast<jsize>(std::char_traits<char>::length(heard));
        auto result = env->NewByteArray(size);
        if (result) env->SetByteArrayRegion(result, 0, size, reinterpret_cast<const jbyte *>(heard));
        return result;
    } catch (...) { return nullptr; }
}

// Who speaks when (own/meeting/MeetingSpeakers.kt), by the same engine: a recording goes in piece by piece, so that hours of it
// need no more memory than minutes.
struct Speakers {
    transcribe_model *model = nullptr;
    transcribe_diarize_session *session = nullptr;
    ~Speakers() { transcribe_diarize_session_free(session); transcribe_model_free(model); }
};

extern "C" JNIEXPORT jlong JNICALL
Java_ly_anoma_hex_own_MeetingSpeakers_00024Native_open(JNIEnv *env, jobject, jstring file, jint threads) {
    try {
        transcribe_log_set([](transcribe_log_level, const char *, void *) {}, nullptr);
        auto made = std::make_unique<Speakers>();
        transcribe_model_load_params load;
        transcribe_model_load_params_init(&load);
        load.backend = TRANSCRIBE_BACKEND_CPU;
        if (transcribe_model_load_file(text(env, file).c_str(), &load, &made->model) != TRANSCRIBE_OK) return 0;
        transcribe_diarize_session_params options;
        transcribe_diarize_session_params_init(&options);
        options.n_threads = std::clamp<int>(threads, 1, 4);
        if (transcribe_diarize_session_init(made->model, &options, &made->session) != TRANSCRIBE_OK ||
            transcribe_diarize_stream_begin(made->session, nullptr) != TRANSCRIBE_OK) return 0;
        return reinterpret_cast<jlong>(made.release());
    } catch (...) { return 0; }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_ly_anoma_hex_own_MeetingSpeakers_00024Native_feed(JNIEnv *env, jobject, jlong handle, jshortArray samples, jint count) {
    try {
        auto speakers = reinterpret_cast<Speakers *>(handle);
        if (!speakers || !samples || count < 1 || count > env->GetArrayLength(samples)) return false;
        std::vector<jshort> sound(count);
        env->GetShortArrayRegion(samples, 0, count, sound.data());
        std::vector<float> pcm(count);
        std::transform(sound.begin(), sound.end(), pcm.begin(), [](jshort s) { return s / 32768.0f; });
        return transcribe_diarize_stream_feed(speakers->session, pcm.data(), count) == TRANSCRIBE_OK;
    } catch (...) { return false; }
}

// From, to (ms) and who, for every turn; null when it failed.
extern "C" JNIEXPORT jlongArray JNICALL
Java_ly_anoma_hex_own_MeetingSpeakers_00024Native_turns(JNIEnv *env, jobject, jlong handle) {
    try {
        auto speakers = reinterpret_cast<Speakers *>(handle);
        if (!speakers || transcribe_diarize_stream_flush(speakers->session) != TRANSCRIBE_OK) return nullptr;
        std::vector<jlong> out;
        for (int i = 0, n = transcribe_diarize_n_segments(speakers->session); i < n; ++i) {
            transcribe_speaker_segment turn;
            transcribe_speaker_segment_init(&turn);
            if (transcribe_diarize_get_segment(speakers->session, i, &turn) != TRANSCRIBE_OK) return nullptr;
            out.insert(out.end(), {turn.t0_ms, turn.t1_ms, turn.speaker_id});
        }
        auto result = env->NewLongArray(static_cast<jsize>(out.size()));
        if (result) env->SetLongArrayRegion(result, 0, static_cast<jsize>(out.size()), out.data());
        return result;
    } catch (...) { return nullptr; }
}

extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_MeetingSpeakers_00024Native_free(JNIEnv *, jobject, jlong handle) { delete reinterpret_cast<Speakers *>(handle); }
