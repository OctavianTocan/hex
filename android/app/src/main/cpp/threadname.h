#pragma once

#include <pthread.h>
#include <sys/prctl.h>

#include <cerrno>
#include <cstdarg>

// Rust's standard library names its threads through prctl, which could also let another process trace this one, so
// check-imports.cmake refuses it. A library's own prctl, which hides Android's from it, can only name a thread.
extern "C" __attribute__((visibility("hidden"))) int prctl(int option, ...) {
    if (option != PR_SET_NAME) { errno = EINVAL; return -1; }
    va_list rest;
    va_start(rest, option);
    const char *name = va_arg(rest, const char *);
    va_end(rest);
    return pthread_setname_np(pthread_self(), name) == 0 ? 0 : -1;
}
