// The app's side of ears/door.blood. A session is one thread that stays inside ears_open for as long as the model is open:
// Blood keeps the model on it, and asks here for the next recording. One session and one decode at a time; cancel may come from
// any thread, whether there is a session or not.
#include <android/asset_manager_jni.h>
#include <jni.h>
#include <sched.h>
#include <malloc.h>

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
    // What goes with it, as ears_app.h says, and what came out.
    std::string told, words;
    bool ready = false, asked = false, answered = false, failed = false, closing = false, over = false;
    std::thread thread;
};

// Which decode runs, and those nobody wants. Every job has a mark of its own: cancelling one never touches another. Jobs only
// grow, so the marks of earlier ones go with the next decode.
std::mutex marks;
std::set<jlong> cancelled;
jlong running = 0;
std::atomic<bool> stop{false};

// The decode `job` begins: false when it was cancelled before.
bool begins(jlong job) {
    std::lock_guard<std::mutex> hold(marks);
    const bool gone = cancelled.count(job);
    cancelled.erase(cancelled.begin(), cancelled.upper_bound(job));
    if (gone) return false;
    running = job; stop = false;
    return true;
}
// It is over: whether it was cancelled on the way.
bool ends() {
    std::lock_guard<std::mutex> hold(marks);
    running = 0;
    return stop.exchange(false);
}

std::vector<uint8_t> bytes(JNIEnv *env, jbyteArray from) {
    std::vector<uint8_t> out(env->GetArrayLength(from));
    env->GetByteArrayRegion(from, 0, static_cast<jsize>(out.size()), reinterpret_cast<jbyte *>(out.data()));
    return out;
}

// Called by Blood, on the session's own thread.
uint32_t next(void *app) {
    Session &s = *static_cast<Session *>(app);
    std::unique_lock<std::mutex> hold(s.lock);
    if (!s.ready) { s.ready = true; s.changed.notify_all(); }
    s.changed.wait(hold, [&] { return s.asked || s.closing; });
    return s.closing ? 0 : static_cast<uint32_t>(s.sound.size());
}
void take(void *app, float *out, size_t n) {
    const auto &sound = static_cast<Session *>(app)->sound;
    std::copy_n(sound.data(), std::min(n, sound.size()), out);
}
// Too many words for the room: the last ones stay out, whole.
uint32_t told(void *app, uint8_t *out, size_t n) {
    const auto &all = static_cast<Session *>(app)->told;
    size_t k = all.size();
    if (k > n) { k = all.rfind('\n', n); if (k == std::string::npos) k = 0; }
    std::memcpy(out, all.data(), k);
    return static_cast<uint32_t>(k);
}
void answer(Session &s, bool failed, std::string words) {
    std::lock_guard<std::mutex> hold(s.lock);
    s.words = std::move(words);
    s.failed = failed; s.asked = false; s.answered = true;
    s.changed.notify_all();
}
void said(void *app, const uint8_t *words, size_t n) { answer(*static_cast<Session *>(app), false, {reinterpret_cast<const char *>(words), n}); }
void failed(void *app) { answer(*static_cast<Session *>(app), true, {}); }
uint32_t stopped(void *) { return stop.load(std::memory_order_relaxed); }

// Bits of `fast` are the phone's fast cores, 0 when it can't tell. A step waits for its slowest part, so this thread keeps to
// them, and with it the ones Blood starts from it. Nobody else uses it.
void keep(jlong fast) {
    cpu_set_t cores;
    if (sched_getaffinity(0, sizeof cores, &cores) != 0) return;
    int left = 0;
    for (int i = 0; i < CPU_SETSIZE; ++i) if (CPU_ISSET(i, &cores)) {
        if (i < 63 && (fast >> i & 1)) ++left; else CPU_CLR(i, &cores);
    }
    if (left) sched_setaffinity(0, sizeof cores, &cores);
}
}

// 0 when the model can't be used. With [assets] the path is that of a file in the app.
extern "C" JNIEXPORT jlong JNICALL
Java_ly_anoma_hex_own_Ears_00024Native_open(JNIEnv *env, jobject, jbyteArray path, jobject assets, jbyteArray vad, jbyteArray more, jint threads, jlong fast) {
    auto s = std::make_unique<Session>();
    const auto file = bytes(env, path), voice = bytes(env, vad), other = bytes(env, more);
    // Looked at where it is, and only until the model is read.
    std::unique_ptr<AAsset, decltype(&AAsset_close)> own(assets ? AAssetManager_open(AAssetManager_fromJava(env, assets), std::string(file.begin(), file.end()).c_str(), AASSET_MODE_BUFFER) : nullptr, AAsset_close);
    const auto held = own ? static_cast<const uint8_t *>(AAsset_getBuffer(own.get())) : nullptr;
    if (assets && !held) return 0;
    const size_t size = held ? AAsset_getLength(own.get()) : 0;
    Session *raw = s.get();
    s->thread = std::thread([raw, file, held, size, voice, other, threads, fast] {
        if (fast) keep(fast);
        const ears_app app{raw, next, take, told, said, failed, stopped};
        ears_open(&app, file.data(), file.size(), held, size, voice.data(), voice.size(), other.data(), other.size(), static_cast<uint32_t>(std::clamp<int>(threads, 1, 4)));
        std::lock_guard<std::mutex> hold(raw->lock);
        raw->over = true;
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
// For exactly this job, whether it runs, waits or is over.
extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_Ears_00024Native_cancel(JNIEnv *, jobject, jlong job) {
    std::lock_guard<std::mutex> hold(marks);
    if (running == job) stop = true;
    else {
        cancelled.insert(job);
        if (cancelled.size() > 64) cancelled.erase(cancelled.begin());
    }
}
// UTF-8, or null when it was cancelled or failed.
extern "C" JNIEXPORT jbyteArray JNICALL
Java_ly_anoma_hex_own_Ears_00024Native_decode(JNIEnv *env, jobject, jlong handle, jshortArray samples, jint count, jbyteArray told, jlong job) {
    auto s = reinterpret_cast<Session *>(handle);
    if (!s || !samples || count < 1 || count > env->GetArrayLength(samples)) return nullptr;
    std::vector<jshort> sound(count);
    env->GetShortArrayRegion(samples, 0, count, sound.data());
    const auto lines = bytes(env, told);
    if (!begins(job)) return nullptr;
    bool done;
    std::string words;
    {
        std::unique_lock<std::mutex> hold(s->lock);
        if (!s->over) {
            s->sound.resize(count);
            std::transform(sound.begin(), sound.end(), s->sound.begin(), [](jshort x) { return x / 32768.0f; });
            s->told.assign(lines.begin(), lines.end());
            s->answered = false; s->asked = true;
            s->changed.notify_all();
            s->changed.wait(hold, [&] { return s->answered || s->over; });
        }
        done = s->answered && !s->failed;
        s->answered = false;
        words.swap(s->words);
        // Nothing anybody said stays behind.
        std::vector<float>().swap(s->sound);
        s->told.clear();
    }
    if (ends() || !done) return nullptr;
    auto out = env->NewByteArray(static_cast<jsize>(words.size()));
    if (out) env->SetByteArrayRegion(out, 0, static_cast<jsize>(words.size()), reinterpret_cast<const jbyte *>(words.data()));
    return out;
}

// Bionic's allocator discards only free pages. The caller has already closed the session and never does this per decode.
extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_Ears_00024Native_purgeUnusedPages(JNIEnv *, jobject) { mallopt(M_PURGE, 0); }
