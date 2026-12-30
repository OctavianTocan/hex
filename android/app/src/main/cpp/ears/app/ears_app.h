/* What an app gives ears_open, which returns when the model is closed. One model at a time in a process. `stopped` is asked from
 * any thread, very often; the others only from the one that called ears_open. */
#pragma once
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
struct ears_app {
    void *app;
    uint32_t (*next)(void *app);
    void (*take)(void *app, float *out, size_t n);
    /* Lines: the language or nothing; the languages it may be in, with commas, or nothing; then the user's own words, one a line. Its length. */
    uint32_t (*told)(void *app, uint8_t *out, size_t n);
    void (*said)(void *app, const uint8_t *words, size_t n);
    /* In place of said: this recording could not be heard. */
    void (*failed)(void *app);
    /* Not 0: nobody wants the words of this recording any more. */
    uint32_t (*stopped)(void *app);
};
__attribute__((visibility("default"))) int32_t ears_open(const struct ears_app *app, const uint8_t *path, size_t path_len, const uint8_t *vad, size_t vad_len, uint32_t threads);
#ifdef __cplusplus
}
#endif
