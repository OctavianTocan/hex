// The door from outside, on a computer: try <model> <voice detector> <extra detector/language file or -> <language, or several with commas> <wav> [own words with commas]
#include <algorithm>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iterator>
#include <mutex>
#include <string>
#include <thread>
#include <vector>
#include "ears_app.h"
using C = std::chrono::steady_clock;
static std::vector<float> sound; static std::string lang, words; static std::mutex m; static std::condition_variable cv;
static bool asked, answered, closing, ready; static std::atomic<uint32_t> stop{0}; static std::atomic<long> asks{0};
static std::string file(const char *p) { std::ifstream f(p, std::ios::binary); return {std::istreambuf_iterator<char>(f), {}}; }
static double run(int after) {
    std::unique_lock<std::mutex> l(m); stop = 0; asks = 0; answered = false; asked = true; cv.notify_all();
    auto t = C::now(); if (after >= 0) { cv.wait_for(l, std::chrono::milliseconds(after), [] { return answered; }); if (answered) return -1; stop = 1; t = C::now(); }
    cv.wait(l, [] { return answered; }); return std::chrono::duration<double, std::milli>(C::now() - t).count();
}
int main(int c, char **v) {
    if (c < 6 || c > 7) { std::fprintf(stderr, "usage: try MODEL VAD EXTRA|- LANG WAV [WORDS]\n"); return 2; }
    auto b = file(v[5]); for (size_t i = 44; i + 1 < b.size(); i += 2) sound.push_back((int16_t)((uint8_t)b[i] | (uint8_t)b[i + 1] << 8) / 32768.f);
    if (sound.empty()) { std::fprintf(stderr, "empty WAV input\n"); return 2; }
    { const std::string l = v[4]; std::string own = c > 6 ? v[6] : ""; const bool one = l.find(',') == std::string::npos;
      std::replace(own.begin(), own.end(), ',', '\n'); lang = (one ? l + "\n\n" : "\n" + l + "\n") + "\n\n\n" + own; }
    const bool withExtra = std::strcmp(v[3], "-") != 0;
    const auto vad = file(v[2]), extra = withExtra ? file(v[3]) : std::string{};
    if (vad.empty() || (withExtra && extra.empty())) { std::fprintf(stderr, "missing detector file\n"); return 2; }
    ears_app app{nullptr,
        [](void *) -> uint32_t { std::unique_lock<std::mutex> l(m); ready = true; cv.notify_all(); cv.wait(l, [] { return asked || closing; }); return closing ? 0 : sound.size(); },
        [](void *, float *o, size_t n) { std::copy_n(sound.data(), n, o); },
        [](void *, uint8_t *o, size_t room) -> uint32_t { const auto n = std::min(room, lang.size()); memcpy(o, lang.data(), n); return n; },
        [](void *, const uint8_t *w, size_t n) { std::lock_guard<std::mutex> l(m); words.assign((const char *)w, n); asked = false; answered = true; cv.notify_all(); },
        [](void *) { std::lock_guard<std::mutex> l(m); words = "(failed)"; asked = false; answered = true; cv.notify_all(); },
        [](void *) -> uint32_t { ++asks; return stop; }};
    int code = -1; std::thread t([&] { code = ears_open(&app, (const uint8_t *)v[1], strlen(v[1]), nullptr, 0, (const uint8_t *)vad.data(), vad.size(), (const uint8_t *)extra.data(), extra.size(), 4); std::lock_guard<std::mutex> l(m); ready = answered = true; cv.notify_all(); });
    { std::unique_lock<std::mutex> l(m); cv.wait(l, [] { return ready; }); }
    if (code >= 0) { printf("could not open: %d\n", code); t.join(); return 1; }
    const double whole = run(-1); const std::string first = words; printf("whole: %.0f ms, asked %ld times\n  %s\n", whole, asks.load(), first.c_str());
    double worst = 0; int n = 0, wrong = 0;
    for (double part : {.05, .15, .3, .45, .6, .75, .9}) { const double took = run((int)(whole * part)); if (took >= 0) { worst = std::max(worst, took); ++n; } run(-1); wrong += words != first; }
    printf("cancelled %d times, gone after %.0f ms at most; the next whole one was different %d times\n", n, worst, wrong);
    { std::lock_guard<std::mutex> l(m); closing = true; cv.notify_all(); } t.join(); printf("closed: %d\n", code);
    return code != 0 || !n || wrong || first.empty() || first == "(failed)";
}
