// Writes down recordings with Freya's Miskal on a computer, through the same freya.h as the keyboard, then tries what a
// keyboard does to it: too little sound, silence, a file that isn't one, and stopping halfway.
//   freya MODEL PIECES LANGUAGE-MODEL THREADS SOUND.wav...   (16 kHz, 16 bits, mono) prints "file<TAB>ms<TAB>text"
#include <chrono>
#include <cstdint>
#include <cstdio>
#include <thread>
#include <vector>

#include <sys/resource.h>

#include "../../../android/app/src/main/cpp/freya.h"

using Clock = std::chrono::steady_clock;
static double since(Clock::time_point from) { return std::chrono::duration<double, std::milli>(Clock::now() - from).count(); }

int main(int count, char **args) {
    if (count < 6) return 64;
    if (Freya::open(args[2], args[2], args[3], 1)) { std::puts("OPENED A FILE THAT ISN'T A MODEL"); return 1; }
    auto model = Freya::open(args[1], args[2], args[3], std::atoi(args[4]));
    if (!model) { std::printf("can't open: %s\n", lct_last_error()); return 1; }
    std::vector<float> longest;
    std::string text, before;
    long long job = 1;
    for (int i = 5; i < count; ++i) {
        FILE *file = std::fopen(args[i], "rb");
        if (!file) return 1;
        std::fseek(file, 44, SEEK_SET);
        std::vector<float> sound;
        int16_t sample;
        while (std::fread(&sample, 2, 1, file) == 1) sound.push_back(sample / 32768.f);
        std::fclose(file);
        const auto start = Clock::now();
        const bool ok = model->write(sound.data(), sound.size(), job++, text);
        std::printf("%s\t%.0f\t%s\n", args[i], since(start), ok ? text.c_str() : "FAILED");
        if (sound.size() > longest.size()) { longest = sound; before = text; }
    }
    int odd = 0;
    for (size_t n : {size_t(0), size_t(1), size_t(1599), size_t(1600), size_t(2000), size_t(4000), size_t(32000)}) {
        const std::vector<float> silence(n + 1, 0.f);
        if (!model->write(silence.data(), n, job++, text)) { std::printf("# %zu quiet samples: FAILED (%s)\n", n, lct_last_error()); ++odd; }
        else if (!text.empty()) std::printf("# %zu quiet samples: \"%s\"\n", n, text.c_str());
    }
    double slowest = 0;
    int stopped = 0;
    for (int after : {0, 5, 30, 100, 250}) {
        const long long mine = job++;
        Clock::time_point asked;
        std::thread stop([&] { std::this_thread::sleep_for(std::chrono::milliseconds(after)); asked = Clock::now(); Freya::drop(mine); });
        const bool ok = model->write(longest.data(), longest.size(), mine, text);
        const auto end = Clock::now();
        stop.join();
        if (!ok) { ++stopped; slowest = std::max(slowest, std::chrono::duration<double, std::milli>(end - asked).count()); }
    }
    const bool again = model->write(longest.data(), longest.size(), job++, text) && text == before;
    rusage peak{};
    getrusage(RUSAGE_SELF, &peak);
    std::printf("# odd sounds failed: %d | stopped %d of 5, %.0f ms at most | the same afterwards: %s | %ld MB at most\n", odd, stopped, slowest, again ? "yes" : "NO", peak.ru_maxrss / 1024);
    return odd || !again;
}
