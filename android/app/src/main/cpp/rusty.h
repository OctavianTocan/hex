#pragma once

#include <pthread.h>
#include <sched.h>
#include <sys/prctl.h>

#include <algorithm>
#include <cerrno>
#include <cstdarg>
#include <cstdio>
#include <string>
#include <vector>

// What our libraries around an engine in Rust share (tiny.cpp, freya.cpp). Each includes it once.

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
