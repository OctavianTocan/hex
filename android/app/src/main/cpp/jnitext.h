#pragma once

#include <jni.h>

#include <string>

/** The bytes of [from], which are UTF-8, or nothing without it. */
static inline std::string text(JNIEnv *env, jbyteArray from) {
    std::string out(from ? env->GetArrayLength(from) : 0, '\0');
    if (!out.empty()) env->GetByteArrayRegion(from, 0, static_cast<jsize>(out.size()), reinterpret_cast<jbyte *>(&out[0]));
    return out;
}
