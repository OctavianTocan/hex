#pragma once

#include <memory>
#include <string>
#include <vector>

#include "audiocpp.h"

// Turns a few seconds of one person's speech into 256 numbers that are alike for the same voice, through audio.cpp's WeSpeaker.
// Used by voices.cpp for Android and by scripts/own/verify/voiceprint.cpp on a computer. One thread at a time uses it.
class Voiceprint {
public:
    /** The engine takes no more than this at once, and less than a second says too little about who it is. */
    static constexpr size_t Rate = 16000, Least = Rate, Most = Rate * 30;

    static std::unique_ptr<Voiceprint> open(const std::string &file, int threads) {
        auto made = std::unique_ptr<Voiceprint>(new Voiceprint());
        audiocpp_model_config config{"wespeaker", nullptr, nullptr, nullptr};
        audiocpp_backend_config processor{"cpu", 0, threads};
        if (audiocpp_registry_create(nullptr, &made->registry) != AUDIOCPP_OK
            || audiocpp_model_load(made->registry, file.c_str(), &config, nullptr, &made->model) != AUDIOCPP_OK
            || audiocpp_session_create(made->model, "spk", "offline", &processor, nullptr, &made->session) != AUDIOCPP_OK) return nullptr;
        return made;
    }
    ~Voiceprint() {
        if (session) audiocpp_session_free(session);
        if (model) audiocpp_model_free(model);
        if (registry) audiocpp_registry_free(registry);
    }
    Voiceprint(const Voiceprint &) = delete;
    Voiceprint &operator=(const Voiceprint &) = delete;

    /** Mono sound at 16 kHz between -1 and 1. The numbers have length one together, so two prints' product says how alike they
     * are, from -1 to 1. Empty when it didn't work. */
    std::vector<float> of(const float *samples, size_t count) {
        if (count < Least || count > Most) return {};
        std::unique_ptr<audiocpp_request, decltype(&audiocpp_request_free)> ask(audiocpp_request_create(), audiocpp_request_free);
        if (!ask || audiocpp_request_set_audio(ask.get(), samples, count, Rate, 1) != AUDIOCPP_OK) return {};
        audiocpp_result *said = nullptr;
        if (audiocpp_session_run(session, ask.get(), &said) != AUDIOCPP_OK) return {};
        std::unique_ptr<audiocpp_result, decltype(&audiocpp_result_free)> result(said, audiocpp_result_free);
        audiocpp_artifact_kind kind;
        const char *name = nullptr;
        const void *bytes = nullptr;
        size_t size = 0;
        if (audiocpp_result_artifact_count(said) < 1
            || audiocpp_result_artifact(said, 0, &kind, &name, &bytes, &size) != AUDIOCPP_OK || size % sizeof(float) != 0) return {};
        const auto *numbers = static_cast<const float *>(bytes);
        return {numbers, numbers + size / sizeof(float)};
    }

private:
    Voiceprint() = default;
    audiocpp_registry *registry = nullptr;
    audiocpp_model *model = nullptr;
    audiocpp_session *session = nullptr;
};
