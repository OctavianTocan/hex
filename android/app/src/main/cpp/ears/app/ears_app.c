#include "ears_app.h"
/* Blood's workers ask too, so it can't be one for each thread. It is set before any of them starts. */
static struct ears_app mine;
void ears_app_hold(const uint8_t *app) { mine = *(const struct ears_app *)app; }
uint32_t ears_app_next(void) { return mine.next(mine.app); }
void ears_app_take(float *out, size_t n) { mine.take(mine.app, out, n); }
uint32_t ears_app_told(uint8_t *out, size_t n) { return mine.told(mine.app, out, n); }
void ears_app_said(const uint8_t *words, size_t n) { mine.said(mine.app, words, n); }
void ears_app_failed(void) { mine.failed(mine.app); }
uint32_t ears_app_stopped(void) { return mine.stopped(mine.app); }
