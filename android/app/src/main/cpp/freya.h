#pragma once

#include <atomic>
#include <memory>
#include <string>

#include "lct.h"

// Freya's Miskal, which writes down English, through its own engine (freyavoiceai/miskal with miskal-in-app.patch). Used by
// freya.cpp for Android and by scripts/own/verify/freya.cpp on a computer.
class Freya {
public:
    /** Null when a file can't be read. [pieces] and [language] are its word pieces and its language model. */
    static std::unique_ptr<Freya> open(const std::string &file, const std::string &pieces, const std::string &language, int threads) {
        lct_set_dropped([] { return running.load() != 0 && dropped.load() == running.load(); });
        // The way its authors measured it, which was also the most exact on our clips.
        const std::string how = "{\"preset\":\"en\",\"lm\":\"" + language + "\",\"threads\":" + std::to_string(threads) + "}";
        LctHandle *model = lct_load_json(file.c_str(), pieces.c_str(), how.c_str());
        return model ? std::unique_ptr<Freya>(new Freya(model)) : nullptr;
    }
    ~Freya() { lct_free(model); }
    Freya(const Freya &) = delete;
    Freya &operator=(const Freya &) = delete;

    /** The words in small letters without punctuation. False when it failed or [job] was dropped. One at a time. */
    bool write(const float *samples, size_t count, long long job, std::string &out) {
        out.clear();
        if (count < SHORTEST) return true;
        running.store(job);
        char *text = lct_transcribe_pcm(model, samples, count, 16000);
        running.store(0);
        if (!text) return false;
        out = text;
        lct_free_string(text);
        return dropped.load() != job;
    }
    static void drop(long long job) { dropped.store(job); }

private:
    explicit Freya(LctHandle *model) : model(model) {}
    /** A tenth of a second: nothing was said in less. */
    static constexpr size_t SHORTEST = 1600;
    inline static std::atomic<long long> dropped{0}, running{0};
    LctHandle *model;
};
