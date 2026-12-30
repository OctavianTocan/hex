// How well voices are told apart on a computer, through the same voiceprint.h as the keyboard. Each "person" is a group of
// recordings from one day (MeetingVoices.kt averages the prints of up to three clips); files are named PERSON-DAY-*.wav, 16 kHz,
// 16 bits, one channel. Build it against audio.cpp's libaudiocpp.
//   voiceprint MODEL SECONDS FILE.wav...
#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <map>

#include <sys/resource.h>

#include "../../../android/app/src/main/cpp/voiceprint.h"

int main(int count, char **args) {
    if (count < 4) return 64;
    audiocpp_log_set([](audiocpp_log_level, const char *, void *) {}, nullptr);
    auto prints = Voiceprint::open(args[1], 4);
    if (!prints) { std::printf("can't open: %s\n", audiocpp_last_error()); return 1; }
    const size_t most = static_cast<size_t>(std::atof(args[2]) * Voiceprint::Rate);
    std::map<std::string, std::vector<float>> groups;  // PERSON-DAY
    double ms = 0, seconds = 0;
    for (int i = 3; i < count; ++i) {
        FILE *in = std::fopen(args[i], "rb");
        if (!in) continue;
        std::fseek(in, 44, SEEK_SET);
        std::vector<float> samples;
        for (int16_t one; samples.size() < most && std::fread(&one, 2, 1, in) == 1;) samples.push_back(one / 32768.f);
        std::fclose(in);
        const auto start = std::chrono::steady_clock::now();
        const auto print = prints->of(samples.data(), samples.size());
        ms += std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - start).count();
        seconds += double(samples.size()) / Voiceprint::Rate;
        if (print.empty()) { std::printf("%s: nothing (%s)\n", args[i], audiocpp_last_error()); continue; }
        std::string name = std::string(args[i]).substr(std::string(args[i]).rfind('/') + 1);
        auto &sum = groups[name.substr(0, name.find('-', name.find('-') + 1))];
        sum.resize(print.size());
        for (size_t j = 0; j < print.size(); ++j) sum[j] += print[j];
    }
    for (auto &[name, sum] : groups) {
        double length = 0;
        for (float one : sum) length += one * one;
        for (float &one : sum) one /= std::sqrt(length);
    }
    std::vector<float> same, other;
    for (auto one = groups.begin(); one != groups.end(); ++one)
        for (auto two = std::next(one); two != groups.end(); ++two) {
            float alike = 0;
            for (size_t j = 0; j < one->second.size(); ++j) alike += one->second[j] * two->second[j];
            (one->first.substr(0, one->first.find('-')) == two->first.substr(0, two->first.find('-')) ? same : other).push_back(alike);
        }
    if (same.empty() || other.empty()) return 1;
    std::sort(same.begin(), same.end());
    std::sort(other.begin(), other.end());
    std::printf("%zu voices | same person, another day: %zu pairs, middle %.2f, least %.2f | others: %zu pairs, middle %.2f, most %.2f\n",
                groups.size(), same.size(), same[same.size() / 2], same[0], other.size(), other[other.size() / 2], other.back());
    for (float line : {.3f, .35f, .4f, .45f, .5f, .55f, .6f})
        std::printf("  from %.2f: %5.1f%% of the same known, %.3f%% of others mistaken\n", line,
                    100. * (same.end() - std::lower_bound(same.begin(), same.end(), line)) / same.size(),
                    100. * (other.end() - std::lower_bound(other.begin(), other.end(), line)) / other.size());
    rusage peak{};
    getrusage(RUSAGE_SELF, &peak);
    std::printf("%.0f ms for %.0f s (%.0f ms a second), %ld MB at most\n", ms, seconds, ms / seconds, peak.ru_maxrss / 1024);
}
