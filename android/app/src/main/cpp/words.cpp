#include <jni.h>

#include <algorithm>
#include <atomic>
#include <cmath>
#include <memory>
#include <string>
#include <vector>

#include "llama.h"

// Language models on the phone's processor, through llama.cpp: what is likely after a text (own/prediction/Sentence.kt), and
// rewriting a text (own/writing/Rewriter.kt). Each model is used by one thread at a time; only stop() comes from another.

namespace {
struct Language {
    llama_model *model = nullptr;
    llama_context *context = nullptr;
    const llama_vocab *vocab = nullptr;
    llama_batch_ext *batch = nullptr;
    /** What the context has read so far. */
    std::vector<llama_token> read, draft;
    bool branching = false;
    std::atomic<bool> stopped{false};
    ~Language() {
        if (batch) llama_batch_ext_free(batch);
        if (context) llama_free(context);
        if (model) llama_model_free(model);
    }
};

std::string text(JNIEnv *env, jbyteArray from) {
    std::string out;
    if (!from) return out;
    out.resize(env->GetArrayLength(from));
    if (!out.empty()) env->GetByteArrayRegion(from, 0, static_cast<jsize>(out.size()), reinterpret_cast<jbyte *>(&out[0]));
    return out;
}

/** [special]: names such as <|im_start|> are the model's own marks, not letters. */
void tokens(const Language &with, const std::string &from, bool special, std::vector<llama_token> &into) {
    if (from.empty()) return;
    std::vector<llama_token> some(from.size() + 8);
    const int count = llama_tokenize(with.vocab, from.data(), static_cast<int32_t>(from.size()), some.data(),
                                     static_cast<int32_t>(some.size()), false, special);
    if (count > 0) into.insert(into.end(), some.begin(), some.begin() + count);
}

void begin(const Language &with, std::vector<llama_token> &all) {
    const llama_token start = llama_vocab_bos(with.vocab);
    if (start != LLAMA_TOKEN_NULL && llama_vocab_get_add_bos(with.vocab)) all.push_back(start);
}

void forget(Language &with) {
    llama_memory_clear(llama_get_memory(with.context), true);
    with.read.clear();
    with.draft.clear();
}

/** Reads on until the context has read [all]; the chances after its last word are there then. */
bool read(Language &with, const std::vector<llama_token> &all, bool draft = false) {
    if (all.empty() || all.size() >= llama_n_ctx_seq(with.context) || (draft && !with.branching)) return false;
    const auto mem = llama_get_memory(with.context);
    const auto extends = [&](const auto &prior) {
        return prior.size() < all.size() && std::equal(prior.begin(), prior.end(), all.begin());
    };
    // Guesses get a disposable sequence. Only verified tokens from the editor survive an edit.
    if (!draft || with.draft.empty() || !extends(with.draft)) {
        if (!with.draft.empty()) {
            llama_memory_seq_rm(mem, 1, -1, -1);
            with.draft.clear();
        }
        if (draft && !with.read.empty() && extends(with.read)) {
            llama_memory_seq_cp(mem, 0, 1, -1, -1);
            with.draft = with.read;
        }
    }
    if (!draft && !extends(with.read)) forget(with);
    auto &prior = draft ? with.draft : with.read;
    const size_t most = llama_n_batch(with.context);
    while (prior.size() < all.size()) {
        const size_t from = prior.size(), to = std::min(all.size(), from + most);
        llama_batch_ext_clear(with.batch);
        for (size_t i = from; i < to; ++i) {
            const int at = llama_batch_ext_add_token(with.batch, draft ? 1 : 0, all[i]);
            if (at < 0) { forget(with); return false; }
            const auto place = static_cast<llama_pos>(i);
            llama_batch_ext_set_pos(with.batch, at, &place);
            if (i + 1 == all.size()) llama_batch_ext_set_output_logits(with.batch, at, true);
        }
        if (with.stopped.load() || llama_process(with.context, LLAMA_PROCESS_TYPE_DECODE, with.batch) != 0) { forget(with); return false; }
        prior.insert(prior.end(), all.begin() + static_cast<long>(from), all.begin() + static_cast<long>(to));
    }
    return true;
}
} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_ly_anoma_hex_own_Language_00024Native_load(JNIEnv *env, jobject, jbyteArray file, jint threads, jint room, jboolean quick, jboolean branching) {
    try {
        // What llama.cpp logs may hold what someone typed.
        llama_log_set([](ggml_log_level, const char *, void *) {}, nullptr);
        static const bool ready = [] { llama_backend_init(); return true; }();
        (void) ready;
        auto made = std::make_unique<Language>();
        auto load = llama_model_default_params();
        load.n_gpu_layers = 0;
        load.load_mode = LLAMA_LOAD_MODE_MMAP;
        // Quicker, for as much memory again as the file is large.
        load.use_extra_bufts = quick;
        made->model = llama_model_load_from_file(text(env, file).c_str(), load);
        if (!made->model) return 0;
        made->vocab = llama_model_get_vocab(made->model);
        auto options = llama_context_default_params();
        options.n_ctx = static_cast<uint32_t>(room);
        options.n_batch = options.n_ubatch = 256;
        options.n_seq_max = branching ? 2 : 1;
        if (branching) {
            made->branching = true;
            options.n_ctx *= 2;
            options.kv_unified = true;
        }
        options.n_threads = options.n_threads_batch = std::clamp<int>(threads, 1, 6);
        options.no_perf = true;
        options.abort_callback = [](void *mine) { return static_cast<Language *>(mine)->stopped.load(); };
        options.abort_callback_data = made.get();
        made->context = llama_init_from_model(made->model, options);
        if (!made->context) return 0;
        made->batch = llama_batch_ext_init(made->context);
        return reinterpret_cast<jlong>(made.release());
    } catch (...) { return 0; }
}

extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_Language_00024Native_free(JNIEnv *, jobject, jlong handle) {
    try { delete reinterpret_cast<Language *>(handle); } catch (...) {}
}

extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_Language_00024Native_stop(JNIEnv *, jobject, jlong handle, jboolean on) {
    reinterpret_cast<Language *>(handle)->stopped.store(on);
}

/** The first token of each of [words], one on a line, as it stands after another word. */
extern "C" JNIEXPORT jintArray JNICALL
Java_ly_anoma_hex_own_Language_00024Native_starts(JNIEnv *env, jobject, jlong handle, jbyteArray words) {
    try {
        const auto &with = *reinterpret_cast<Language *>(handle);
        const std::string all = text(env, words);
        std::vector<jint> found;
        std::vector<llama_token> some;
        for (size_t from = 0; from < all.size();) {
            size_t to = all.find('\n', from);
            if (to == std::string::npos) to = all.size();
            some.clear();
            tokens(with, " " + all.substr(from, to - from), false, some);
            found.push_back(some.empty() ? -1 : some[0]);
            from = to + 1;
        }
        const auto count = static_cast<jsize>(found.size());
        auto result = env->NewIntArray(count);
        if (result) env->SetIntArrayRegion(result, 0, count, found.data());
        return result;
    } catch (...) { return nullptr; }
}

/** How likely each token is after [said], or null when it can't tell. */
extern "C" JNIEXPORT jfloatArray JNICALL
Java_ly_anoma_hex_own_Language_00024Native_next(JNIEnv *env, jobject, jlong handle, jbyteArray said, jboolean draft) {
    try {
        auto &with = *reinterpret_cast<Language *>(handle);
        std::vector<llama_token> all;
        begin(with, all);
        tokens(with, text(env, said), false, all);
        if (!read(with, all, draft)) return nullptr;
        const float *scores = llama_get_logits_ith(with.context, -1);
        if (!scores) return nullptr;
        const int count = llama_vocab_n_tokens(with.vocab);
        const float top = *std::max_element(scores, scores + count);
        std::vector<float> chances(count);
        double sum = 0;
        for (int i = 0; i < count; ++i) sum += chances[i] = std::exp(scores[i] - top);
        for (float &one : chances) one = static_cast<float>(one / sum);
        auto result = env->NewFloatArray(count);
        if (result) env->SetFloatArrayRegion(result, 0, count, chances.data());
        return result;
    } catch (...) { return nullptr; }
}

/** Reads a request: [head] and [tail] hold the model's own marks, and [body] is only ever text. Its length in tokens, or -1
 * when there is no room for it and an answer [longer] times as long as the body, or 0 when it was stopped. */
extern "C" JNIEXPORT jint JNICALL
Java_ly_anoma_hex_own_Language_00024Native_ask(JNIEnv *env, jobject, jlong handle, jbyteArray head, jbyteArray body, jbyteArray tail, jfloat longer) {
    try {
        auto &with = *reinterpret_cast<Language *>(handle);
        std::vector<llama_token> all;
        begin(with, all);
        tokens(with, text(env, head), true, all);
        const size_t before = all.size();
        tokens(with, text(env, body), false, all);
        const size_t own = all.size() - before;
        tokens(with, text(env, tail), true, all);
        if (all.size() + static_cast<size_t>(static_cast<float>(own) * longer) + 64 > llama_n_ctx(with.context)) return -1;
        return read(with, all) ? static_cast<jint>(own) : 0;
    } catch (...) { return 0; }
}

/** The next piece of the answer in UTF-8, which may end inside a letter; null at its end, and a single 0 when it broke off. */
extern "C" JNIEXPORT jbyteArray JNICALL
Java_ly_anoma_hex_own_Language_00024Native_more(JNIEnv *env, jobject, jlong handle) {
    try {
        auto &with = *reinterpret_cast<Language *>(handle);
        const auto broken = [&] {
            const jbyte zero = 0;
            auto one = env->NewByteArray(1);
            if (one) env->SetByteArrayRegion(one, 0, 1, &zero);
            return one;
        };
        if (with.stopped.load() || with.read.empty()) return broken();
        const float *scores = llama_get_logits_ith(with.context, -1);
        if (!scores) return broken();
        // Always the likeliest: a text that is put right should come out the same every time.
        const auto best = static_cast<llama_token>(std::max_element(scores, scores + llama_vocab_n_tokens(with.vocab)) - scores);
        if (llama_vocab_is_eog(with.vocab, best)) return nullptr;
        char piece[256];
        const int size = std::max(0, llama_token_to_piece(with.vocab, best, piece, sizeof piece, 0, true));
        auto all = with.read;
        all.push_back(best);
        // Without room for more, this piece is the last one: the next call finds nothing read and says so.
        if (!read(with, all)) forget(with);
        auto result = env->NewByteArray(size);
        if (result) env->SetByteArrayRegion(result, 0, size, reinterpret_cast<const jbyte *>(piece));
        return result;
    } catch (...) { return env->NewByteArray(1); } // A new array holds a 0: broken off.
}

extern "C" JNIEXPORT void JNICALL
Java_ly_anoma_hex_own_Language_00024Native_clear(JNIEnv *, jobject, jlong handle) {
    forget(*reinterpret_cast<Language *>(handle));
}
