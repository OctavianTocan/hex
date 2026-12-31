#pragma once

#include <cstdlib>
#include <functional>
#include <memory>
#include <string>

#include "audiocpp.h"

// Reading aloud with a downloaded voice, through audio.cpp. Used by voices.cpp for Android and by scripts/own/verify/voice.cpp
// on a computer, so that what is measured there is what runs on the phone. One thread at a time uses a voice.
class Voice {
public:
    enum Said { Done = 0, Stopped = 1, Failed = 2 };
    /** Gets the next sound, mono between -1 and 1. False stops reading. */
    using Sound = std::function<bool(const float *samples, size_t count, int rate)>;

    /** Null when the file can't be opened. [language] is the model's own name for it, only for a family that asks for one. */
    static std::unique_ptr<Voice> open(const std::string &file, const std::string &family, const std::string &language, int threads) {
        auto voice = std::unique_ptr<Voice>(new Voice());
        voice->threads = threads;
        // These hear the language from the text or know it from the speaker, and refuse to be told another name for it.
        voice->told = family != "gradium_phonon" && family != "kokoro_tts" && family.rfind("pocket_tts", 0) != 0;
        voice->byName = family == "lfm3_audio";
        voice->seeds = family != "chotu_tts";
        voice->wanders = family == "zonos3";
        if (voice->wanders) voice->keeps = "speaker_embedding_file";
        // The others with eSpeak look for its data where AUDIOCPP_ESPEAK_DATA says.
        if (family == "sanotts" || family == "kitten_tts") voice->sounds = family + ".espeak_data_path";
        if (audiocpp_registry_create(nullptr, &voice->registry) != AUDIOCPP_OK) return nullptr;
        Options load;
        if (!language.empty()) audiocpp_options_set(load.all, "language", language.c_str());
        audiocpp_model_config config{family.c_str(), nullptr, nullptr, nullptr};
        if (audiocpp_model_load(voice->registry, file.c_str(), &config, load.all, &voice->model) != AUDIOCPP_OK) return nullptr;
        return voice->ready() ? std::move(voice) : nullptr;
    }
    ~Voice() {
        if (session) audiocpp_session_free(session);
        if (model) audiocpp_model_free(model);
        if (registry) audiocpp_registry_free(registry);
    }
    Voice(const Voice &) = delete;
    Voice &operator=(const Voice &) = delete;

    /** Says [text]. [speaker] is one of the model's own, or, with [file], a voice kept in a file beside it. */
    Said say(const std::string &text, const std::string &language, const std::string &speaker, const std::string &file, float speed,
             const Sound &sound) {
        if (!ready()) return Failed;
        std::unique_ptr<audiocpp_request, decltype(&audiocpp_request_free)> ask(audiocpp_request_create(), audiocpp_request_free);
        if (!ask || audiocpp_request_set_text(ask.get(), text.c_str(), told && !language.empty() ? language.c_str() : nullptr) != AUDIOCPP_OK) return Failed;
        if (!file.empty()) audiocpp_request_set_option(ask.get(), keeps, file.c_str());
        else if (!speaker.empty() && byName) audiocpp_request_set_voice_id(ask.get(), speaker.c_str());
        else if (!speaker.empty()) audiocpp_request_set_option(ask.get(), "voice_id", speaker.c_str());
        // The same start for every sentence, or a voice would sound a little different in each.
        if (seeds) audiocpp_request_set_option(ask.get(), "seed", "7");
        // Left to chance as its makers do it, ZONOS3 goes on with nonsense after a very short text: nine seconds after "Da.". So it gets little
        // chance, and an end: 15 of its steps make a second, and nobody takes longer than an eighth of one for a letter.
        if (wanders) {
            audiocpp_request_set_option(ask.get(), "temperature", "0.4");
            audiocpp_request_set_option(ask.get(), "max_tokens", std::to_string(22 + 2 * text.size()).c_str());
        }
        if (speed > 0) audiocpp_request_set_option(ask.get(), "speed", std::to_string(speed).c_str());

        To to{&sound};
        const Said said = whole ? once(ask.get(), to) : pulls ? pull(ask.get(), to) : push(ask.get(), to);
        // What a stopped run leaves behind isn't used again; the model stays.
        if (said != Done) { audiocpp_session_free(session); session = nullptr; }
        return said;
    }

private:
    Voice() = default;
    struct Options {
        audiocpp_options *all = audiocpp_options_create();
        ~Options() { audiocpp_options_free(all); }
    };
    struct To { const Sound *sound; bool stopped = false; };
    struct Stop {};

    bool ready() {
        if (session) return true;
        audiocpp_backend_config processor{"cpu", 0, threads};
        whole = !audiocpp_model_supports(model, "tts", "streaming");
        Options own;
        const char *data = std::getenv("AUDIOCPP_ESPEAK_DATA");
        if (!sounds.empty() && data) audiocpp_options_set(own.all, sounds.c_str(), data);
        if (audiocpp_session_create(model, "tts", whole ? "offline" : "streaming", &processor, own.all, &session) != AUDIOCPP_OK) return false;
        if (whole) return true;
        audiocpp_stream_output_kind gives = AUDIOCPP_STREAM_OUTPUT_FINAL_RESULT;
        audiocpp_stream_policy(session, nullptr, &gives, nullptr, nullptr);
        pulls = gives == AUDIOCPP_STREAM_OUTPUT_PULL_EVENTS;
        return true;
    }

    static bool pass(const audiocpp_event *event, To &to) { return pass(audiocpp_event_as_result(event), to); }
    static bool pass(const audiocpp_result *part, To &to) {
        const float *samples = nullptr;
        size_t count = 0;
        int rate = 0, channels = 0;
        if (audiocpp_result_audio(part, &samples, &count, &rate, &channels) == AUDIOCPP_OK && count > 0 && channels == 1
            && !(*to.sound)(samples, count, rate)) return !(to.stopped = true);
        for (size_t i = 0; i < audiocpp_result_named_audio_count(part); ++i)
            if (audiocpp_result_named_audio(part, i, nullptr, &samples, &count, &rate, &channels) == AUDIOCPP_OK && count > 0
                && channels == 1 && !(*to.sound)(samples, count, rate)) return !(to.stopped = true);
        return true;
    }

    /** Models that have nothing before all of it is made. They get short pieces (own/speech/Voices.kt). */
    Said once(const audiocpp_request *ask, To &to) {
        audiocpp_result *all = nullptr;
        if (audiocpp_session_run(session, ask, &all) != AUDIOCPP_OK) return Failed;
        pass(all, to);
        audiocpp_result_free(all);
        return to.stopped ? Stopped : Done;
    }

    /** Models that make sound step by step when asked: stopping is not asking again. */
    Said pull(const audiocpp_request *ask, To &to) {
        if (audiocpp_stream_start(session, ask) != AUDIOCPP_OK) return Failed;
        while (true) {
            audiocpp_event *event = nullptr;
            if (audiocpp_stream_next_event(session, &event) != AUDIOCPP_OK) return Failed;
            if (!event) break;
            const bool on = pass(event, to);
            audiocpp_event_free(event);
            if (!on) return Stopped;
        }
        audiocpp_stream_reset(session);
        return Done;
    }

    /** Models that run through and hand their sound over on the way: only leaving the call stops them. */
    Said push(const audiocpp_request *ask, To &to) {
        audiocpp_stream_set_event_callback(session, [](const audiocpp_event *event, void *user) {
            if (!pass(event, *static_cast<To *>(user))) throw Stop();
        }, &to);
        audiocpp_result *all = nullptr;
        audiocpp_status status = audiocpp_stream_start(session, ask);
        if (status == AUDIOCPP_OK) status = audiocpp_stream_finish(session, &all);
        if (all) audiocpp_result_free(all);
        audiocpp_stream_set_event_callback(session, nullptr, nullptr);
        return to.stopped ? Stopped : status == AUDIOCPP_OK ? Done : Failed;
    }

    audiocpp_registry *registry = nullptr;
    audiocpp_model *model = nullptr;
    audiocpp_session *session = nullptr;
    int threads = 4;
    bool pulls = false, whole = false;
    bool told = false;
    /** It takes its speaker as a voice, not as an option. */
    bool byName = false;
    /** It can be given the start of its chance. */
    bool seeds = true;
    bool wanders = false;
    std::string sounds;
    /** What it calls a speaker that is kept in a file. */
    const char *keeps = "voice_embedding_file";
};
