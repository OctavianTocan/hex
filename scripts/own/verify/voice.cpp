// Reads a text with a voice on a computer, through the same voice.h as the keyboard: how soon the first sound is there, how
// long the rest takes, how fast it stops, and that it still speaks afterwards. Build it against audio.cpp's libaudiocpp.
// VOICE_THREADS=1 makes the processor's time say what a voice costs, also while the computer has other work.
//   voice MODEL FAMILY MODEL-LANGUAGE|- LANGUAGE|- SPEAKER|- VOICE-FILE|- OUT.wav TEXT
#include <chrono>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <vector>

#include <sys/resource.h>

#include "../../../android/app/src/main/cpp/voice.h"

using Clock = std::chrono::steady_clock;
static double since(Clock::time_point from) { return std::chrono::duration<double, std::milli>(Clock::now() - from).count(); }
static double worked() {
    rusage now{};
    getrusage(RUSAGE_SELF, &now);
    return (now.ru_utime.tv_sec + now.ru_stime.tv_sec) * 1000.0 + (now.ru_utime.tv_usec + now.ru_stime.tv_usec) / 1000.0;
}
static std::string given(const char *from) { return std::strcmp(from, "-") ? from : ""; }

int main(int count, char **args) {
    if (count != 9) return 64;
    auto start = Clock::now();
    auto voice = Voice::open(args[1], args[2], given(args[3]), std::getenv("VOICE_THREADS") ? std::atoi(std::getenv("VOICE_THREADS")) : 4);
    if (!voice) { std::printf("can't open: %s\n", audiocpp_last_error()); return 1; }
    const double open = since(start);
    std::vector<int16_t> all;
    int rate = 0;
    double first = 0;
    const double before = worked();
    start = Clock::now();
    auto said = voice->say(args[8], given(args[4]), given(args[5]), given(args[6]), 0, [&](const float *samples, size_t n, int r) {
        if (all.empty()) first = since(start);
        rate = r;
        for (size_t i = 0; i < n; ++i) all.push_back(static_cast<int16_t>(std::max(-1.f, std::min(1.f, samples[i])) * 32767));
        return true;
    });
    const double took = since(start), work = worked() - before;
    if (said != Voice::Done || !rate) { std::printf("said %d: %s\n", said, audiocpp_last_error()); return 1; }
    const double seconds = double(all.size()) / rate;

    // Stop at the first sound, then say something again.
    Clock::time_point asked;
    said = voice->say(args[8], given(args[4]), given(args[5]), given(args[6]), 0, [&](const float *, size_t, int) { asked = Clock::now(); return false; });
    const double stop = since(asked);
    size_t again = 0;
    const auto then = voice->say(args[8], given(args[4]), given(args[5]), given(args[6]), 0, [&](const float *, size_t n, int) { again += n; return true; });

    if (FILE *out = std::fopen(args[7], "wb")) {
        const uint32_t bytes = static_cast<uint32_t>(all.size() * 2), whole = bytes + 36, sixteen = 16, r = rate, second = rate * 2;
        const uint16_t one = 1, two = 2, bits = 16;
        std::fwrite("RIFF", 1, 4, out); std::fwrite(&whole, 4, 1, out); std::fwrite("WAVEfmt ", 1, 8, out); std::fwrite(&sixteen, 4, 1, out);
        std::fwrite(&one, 2, 1, out); std::fwrite(&one, 2, 1, out); std::fwrite(&r, 4, 1, out); std::fwrite(&second, 4, 1, out);
        std::fwrite(&two, 2, 1, out); std::fwrite(&bits, 2, 1, out); std::fwrite("data", 1, 4, out); std::fwrite(&bytes, 4, 1, out);
        std::fwrite(all.data(), 2, all.size(), out); std::fclose(out);
    }
    rusage peak{};
    getrusage(RUSAGE_SELF, &peak);
    std::printf("open %.0f ms | first sound %.0f ms | %.1f s of speech at %d Hz in %.0f ms (%.0f ms a second, %.0f of work) | stop: %s in %.0f ms | again: %s, %s length | %ld MB at most\n",
                open, first, seconds, rate, took, took / seconds, work / seconds, said == Voice::Stopped ? "yes" : "NO", stop,
                then == Voice::Done ? "yes" : "NO", again == all.size() ? "same" : "OTHER", peak.ru_maxrss / 1024);
}
