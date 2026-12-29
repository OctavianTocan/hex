#include <jni.h>
#include <pthread.h>
#include <sched.h>
#include <sys/prctl.h>

#include <algorithm>
#include <atomic>
#include <cerrno>
#include <cstdarg>
#include <cstdio>
#include <memory>
#include <string>
#include <vector>

#include "tinyasr.h"
#include "tinylid.h"

// Telegram's TinyASR (cpp/tinyasr), a library of its own that loads only once one of its models is chosen. It takes one
// language per recording: with several to choose from, its language model hears which one was spoken first.

static std::atomic<jlong> dropped{0};

// Rust's standard library names its threads through prctl, which could also let another process trace this one, so
// check-imports.cmake refuses it. This library's own prctl, which hides Android's from it, can only name a thread.
extern "C" __attribute__((visibility("hidden"))) int prctl(int option, ...) {
    if (option != PR_SET_NAME) { errno = EINVAL; return -1; }
    va_list rest;
    va_start(rest, option);
    const char *name = va_arg(rest, const char *);
    va_end(rest);
    return pthread_setname_np(pthread_self(), name) == 0 ? 0 : -1;
}

namespace {
struct Engine {
    tinyasr_models *speech = nullptr;
    TinylidModel *language = nullptr;
    ~Engine() { tinylid_free(language); tinyasr_free(speech); }
};

std::string text(JNIEnv *env, jstring from) {
    std::string out;
    if (!from) return out;
    if (const char *chars = env->GetStringUTFChars(from, nullptr)) { out = chars; env->ReleaseStringUTFChars(from, chars); }
    return out;
}

std::vector<uint8_t> bytes(JNIEnv *env, jbyteArray from) {
    std::vector<uint8_t> out(from ? env->GetArrayLength(from) : 0);
    if (!out.empty()) env->GetByteArrayRegion(from, 0, static_cast<jsize>(out.size()), reinterpret_cast<jbyte *>(out.data()));
    return out;
}

/** The cores close to the strongest (cpu_capacity), as tinyasr.h advises: a step waits for its slowest part. */
struct Cores { cpu_set_t set; int count = 0; };
const Cores &bigCores() {
    static const Cores big = [] {
        Cores out;
        CPU_ZERO(&out.set);
        std::vector<int> rated;
        for (int i = 0; i < CPU_SETSIZE; ++i) {
            FILE *file = fopen(("/sys/devices/system/cpu/cpu" + std::to_string(i) + "/cpu_capacity").c_str(), "r");
            if (!file) break;
            int capacity = 0;
            if (fscanf(file, "%d", &capacity) != 1) capacity = 0;
            fclose(file);
            rated.push_back(capacity);
        }
        const int top = rated.empty() ? 0 : *std::max_element(rated.begin(), rated.end());
        for (size_t i = 0; top > 0 && i < rated.size(); ++i)
            if (rated[i] * 10 >= top * 9) { CPU_SET(i, &out.set); ++out.count; }
        return out;
    }();
    return big;
}

/** The transcription thread is shared with the other engines, so it gets its own cores back afterwards. */
struct Pinned {
    cpu_set_t before;
    bool changed = false;
    Pinned() {
        const auto &big = bigCores();
        changed = big.count > 0 && sched_getaffinity(0, sizeof before, &before) == 0 &&
            sched_setaffinity(0, sizeof big.set, &big.set) == 0;
    }
    ~Pinned() { if (changed) sched_setaffinity(0, sizeof before, &before); }
};
}

/** A session, or 0 when one of the files can't be read. */
extern "C" JNIEXPORT jlong JNICALL
Java_ly_anoma_hex_own_TinyAsr_00024Native_load(JNIEnv *env, jobject, jbyteArray model, jbyteArray voice, jbyteArray language) {
    try {
        auto engine = std::make_unique<Engine>();
        const auto vad = bytes(env, voice);
        {
            const auto weights = bytes(env, model);
            if (env->ExceptionCheck()) return 0;
            engine->speech = tinyasr_load(weights.data(), weights.size(), vad.data(), vad.size(), nullptr, 0);
        }
        if (!engine->speech) return 0;
        const auto listener = bytes(env, language);
        engine->language = tinylid_load(listener.data(), listener.size());
        if (!engine->language || tinylid_set_vad(engine->language, vad.data(), vad.size()) != 0) return 0;
        const auto threads = static_cast<uint32_t>(std::clamp(bigCores().count, 1, 4));
        tinyasr_set_threads(engine->speech, threads);
        tinylid_set_threads(engine->language, threads);
        return reinterpret_cast<jlong>(engine.release());
    } catch (...) { return 0; }
}

extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_TinyAsr_00024Native_free(JNIEnv *, jobject, jlong handle) { delete reinterpret_cast<Engine *>(handle); }

extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_TinyAsr_00024Native_abort(JNIEnv *, jobject, jlong job) { dropped.store(job); }

/** UTF-8: one JSON array of words per line ({"text", "join"}), or null when it failed or [job] was dropped. [languages]:
 * comma-separated codes, the preferred one first. [words]: the person's own, comma-separated. */
extern "C" JNIEXPORT jbyteArray JNICALL
Java_ly_anoma_hex_own_TinyAsr_00024Native_decode(JNIEnv *env, jobject, jlong handle, jshortArray samples, jint count,
                                                 jstring languages, jstring words, jlong job) {
    try {
        auto engine = reinterpret_cast<Engine *>(handle);
        if (!engine || !samples || count < 1 || count > env->GetArrayLength(samples)) return nullptr;
        std::vector<jshort> sound(count);
        env->GetShortArrayRegion(samples, 0, count, sound.data());
        if (env->ExceptionCheck()) return nullptr;
        std::vector<float> pcm(count);
        std::transform(sound.begin(), sound.end(), pcm.begin(), [](jshort s) { return s / 32768.0f; });
        const Pinned pinned;
        const std::string among = text(env, languages);
        std::string spoken = among.substr(0, among.find(','));
        if (spoken.size() != among.size()) {
            char heard[32];
            if (tinylid_detect(engine->language, pcm.data(), pcm.size(), among.c_str(), heard, sizeof heard, nullptr) == 1)
                spoken = heard;
        }
        if (dropped.load() == job) return nullptr;
        const std::unique_ptr<tinyasr_file, void (*)(tinyasr_file *)> file(
            tinyasr_file_new(engine->speech, spoken.c_str(), 0, nullptr, 0), tinyasr_file_free);
        if (!file) return nullptr;
        const std::string own = text(env, words);
        if (!own.empty()) tinyasr_file_set_context(file.get(), own.c_str(), nullptr, nullptr, 0);
        std::string out;
        // Fed a second at a time, so a dropped dictation stops at the next piece.
        const auto drain = [&] {
            while (const char *piece = tinyasr_file_next(file.get())) {
                out += piece;
                out += '\n';
                if (dropped.load() == job) return false;
            }
            return dropped.load() != job;
        };
        for (size_t from = 0; from < pcm.size(); from += 16000) {
            tinyasr_file_push(file.get(), pcm.data() + from, std::min<size_t>(16000, pcm.size() - from));
            if (!drain()) return nullptr;
        }
        tinyasr_file_finish(file.get());
        if (!drain()) return nullptr;
        auto result = env->NewByteArray(static_cast<jsize>(out.size()));
        if (result) env->SetByteArrayRegion(result, 0, static_cast<jsize>(out.size()), reinterpret_cast<const jbyte *>(out.data()));
        return result;
    } catch (...) { return nullptr; }
}
