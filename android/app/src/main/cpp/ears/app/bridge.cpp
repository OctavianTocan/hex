// The app's side of ears/door.blood. A session is one thread that stays inside ears_open for as long as the model is open:
// Blood keeps the model on it, and asks here for the next recording. One decode at a time; cancel may come from any thread.
#include <jni.h>

#include <algorithm>
#include <atomic>
#include <condition_variable>
#include <cstring>
#include <memory>
#include <mutex>
#include <set>
#include <string>
#include <thread>
#include <vector>

#include "ears_app.h"

namespace {
struct Session {
    std::mutex lock;
    std::condition_variable changed;
    std::vector<float> sound;
    std::string language, words;
    bool ready = false, asked = false, answered = false, closing = false, over = false;
    int why = 0;
    std::thread thread;
    // Every job has a mark of its own, which goes with it: cancelling one never touches another.
    std::set<jlong> cancelled;
    std::atomic<bool> stop{false};
    jlong job = 0;
};

std::vector<uint8_t> bytes(JNIEnv *env, jbyteArray from) {
    std::vector<uint8_t> out(env->GetArrayLength(from));
    env->GetByteArrayRegion(from, 0, static_cast<jsize>(out.size()), reinterpret_cast<jbyte *>(out.data()));
    return out;
}
}

// Called by Blood, on the session's own thread.
static uint32_t next(void *app) {
    Session &s = *static_cast<Session *>(app);
    std::unique_lock<std::mutex> hold(s.lock);
    if (!s.ready) { s.ready = true; s.changed.notify_all(); }
    s.changed.wait(hold, [&] { return s.asked || s.closing; });
    if (s.closing) return 0;
    return static_cast<uint32_t>(s.sound.size());
}
static void take(void *app, float *out, size_t n) {
    const auto &sound = static_cast<Session *>(app)->sound;
    std::copy_n(sound.data(), std::min(n, sound.size()), out);
}
static uint32_t language(void *app, uint8_t *out, size_t n) {
    const auto &code = static_cast<Session *>(app)->language;
    const size_t k = std::min(n, code.size());
    std::memcpy(out, code.data(), k);
    return static_cast<uint32_t>(k);
}
static void said(void *app, const uint8_t *words, size_t n) {
    Session &s = *static_cast<Session *>(app);
    std::lock_guard<std::mutex> hold(s.lock);
    s.words.assign(reinterpret_cast<const char *>(words), n);
    s.asked = false; s.answered = true;
    s.changed.notify_all();
}

static uint32_t stopped(void *app) { return static_cast<Session *>(app)->stop.load(std::memory_order_relaxed); }

// 0 when the model can't be used.
extern "C" JNIEXPORT jlong JNICALL
Java_ly_anoma_hex_own_Ears_00024Native_open(JNIEnv *env, jobject, jbyteArray path, jbyteArray vad, jint threads) {
    auto s = std::make_unique<Session>();
    const auto file = bytes(env, path), voice = bytes(env, vad);
    Session *raw = s.get();
    s->thread = std::thread([raw, file, voice, threads] {
        const ears_app app{raw, next, take, language, said, stopped};
        const int why = ears_open(&app, file.data(), file.size(), voice.data(), voice.size(), static_cast<uint32_t>(std::clamp<int>(threads, 1, 4)));
        std::lock_guard<std::mutex> hold(raw->lock);
        raw->why = why ? why : 2; raw->over = true;
        raw->changed.notify_all();
    });
    {
        std::unique_lock<std::mutex> hold(s->lock);
        s->changed.wait(hold, [&] { return s->ready || s->over; });
        if (!s->over) return reinterpret_cast<jlong>(s.release());
    }
    s->thread.join();
    return 0;
}
extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_Ears_00024Native_close(JNIEnv *, jobject, jlong handle) {
    std::unique_ptr<Session> s(reinterpret_cast<Session *>(handle));
    if (!s) return;
    { std::lock_guard<std::mutex> hold(s->lock); s->closing = true; s->changed.notify_all(); }
    s->thread.join();
}
// For exactly this job, from any thread, whether it runs, waits or is over.
extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_Ears_00024Native_cancel(JNIEnv *, jobject, jlong handle, jlong job) {
    auto s = reinterpret_cast<Session *>(handle);
    if (!s) return;
    std::lock_guard<std::mutex> hold(s->lock);
    if (s->job == job) s->stop = true;
    else if (s->cancelled.size() < 64) s->cancelled.insert(job);
}
// How the last decode ended: 0 with words, 1 cancelled, 2 the engine is gone.
extern "C" JNIEXPORT jint JNICALL
Java_ly_anoma_hex_own_Ears_00024Native_ended(JNIEnv *, jobject, jlong handle) { auto s = reinterpret_cast<Session *>(handle); return s ? s->why : 2; }
// UTF-8, or null: [ended] says why.
extern "C" JNIEXPORT jbyteArray JNICALL
Java_ly_anoma_hex_own_Ears_00024Native_decode(JNIEnv *env, jobject, jlong handle, jshortArray samples, jint count, jbyteArray language, jlong job) {
    auto s = reinterpret_cast<Session *>(handle);
    if (!s || !samples || count < 1 || count > env->GetArrayLength(samples)) return nullptr;
    std::vector<jshort> sound(count);
    env->GetShortArrayRegion(samples, 0, count, sound.data());
    const auto code = bytes(env, language);
    std::string words;
    {
        std::unique_lock<std::mutex> hold(s->lock);
        if (s->over) { s->why = 2; return nullptr; }
        if (s->cancelled.erase(job)) { s->why = 1; return nullptr; }
        s->job = job; s->stop = false;
        s->sound.resize(count);
        std::transform(sound.begin(), sound.end(), s->sound.begin(), [](jshort x) { return x / 32768.0f; });
        s->language.assign(code.begin(), code.end());
        s->answered = false; s->asked = true;
        s->changed.notify_all();
        s->changed.wait(hold, [&] { return s->answered || s->over; });
        const bool dropped = s->stop;
        s->job = 0; s->stop = false;
        s->why = !s->answered ? 2 : dropped ? 1 : 0;
        if (s->why) return nullptr;
        words.swap(s->words);
    }
    auto out = env->NewByteArray(static_cast<jsize>(words.size()));
    if (out) env->SetByteArrayRegion(out, 0, static_cast<jsize>(words.size()), reinterpret_cast<const jbyte *>(words.data()));
    return out;
}
