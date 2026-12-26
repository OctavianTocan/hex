package ly.anoma.hex.own

import ly.anoma.hex.R

/** Each file is pinned to one revision and checked by ModelStore before first use. */
internal enum class Writer(val title: Int, val detail: Int, val prompt: WritingPrompt, val model: Language) {
    QwenSmall(R.string.own_qwen35, R.string.own_qwen35_detail, WritingPrompt.Qwen,
        Language("qwen3.5-0.8b", 532517120L, "bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517",
            "unsloth/Qwen3.5-0.8B-GGUF/resolve/6ab461498e2023f6e3c1baea90a8f0fe38ab64d0/Qwen3.5-0.8B-Q4_K_M.gguf",
            threads = 4, room = 4096, idle = 20, roomy = 11_000_000_000L)),
    Loqira(R.string.own_loqira, R.string.own_loqira_detail, WritingPrompt.Loqira,
        Language("loqira-gec", 563035616L, "893f573db88f587e823b66847e06049cdb3029eff6177d92f6577179f7178871",
            "loqira/Qwen3.5-0.8B-GEC-KAZ-RUS-ENG/resolve/ced469768d40dffc899fe459efb66a4a07aeabee/Qwen3.5-0.8B-GEC-KAZ-RUS-ENG.Q4_0.gguf",
            threads = 4, room = 2048, idle = 20, roomy = 11_000_000_000L)),
    Liquid(R.string.own_liquid, R.string.own_liquid_detail, WritingPrompt.ChatML,
        Language("lfm2.5-1.2b", 695755488L, "bb741ebb106d543e9de114b843a3d3d73d51c74b5801e69da2abde821a0cb3e1",
            "LiquidAI/LFM2.5-1.2B-Instruct-GGUF/resolve/8ed288026e23958ad9dfa92d53ed773a8eee7125/LFM2.5-1.2B-Instruct-QAD-Q4_0.gguf",
            threads = 4, room = 4096, idle = 20, roomy = 11_000_000_000L)),
    Lfm(R.string.own_lfm, R.string.own_rewrite_detail, WritingPrompt.Liquid,
        Language("lfm3-1.7b", 1049615680L, "43a7d09a0e9cba91b63eb7052488b9564569bddfd65754d2e426465e572a7452",
            "LiquidAI/LFM3-1.7B-GGUF/resolve/cd0c74c575b5c416f3011b5b4c298077f26ca8c2/LFM3-1.7B-QAD-Q4_0.gguf",
            threads = 4, room = 4096, idle = 25, roomy = 11_000_000_000L)),
    Qwen(R.string.own_qwen3, R.string.own_qwen3_detail, WritingPrompt.Qwen,
        Language("qwen3-1.7b", 1107409472L, "b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897",
            "unsloth/Qwen3-1.7B-GGUF/resolve/d7f544eead698dbd1f15126ef60b45a1e1933222/Qwen3-1.7B-Q4_K_M.gguf",
            threads = 4, room = 4096, idle = 20, roomy = 11_000_000_000L)),
    QwenChat(R.string.own_qwen25, R.string.own_qwen25_detail, WritingPrompt.ChatML,
        Language("qwen2.5-1.5b", 1117320736L, "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
            "Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/91cad51170dc346986eccefdc2dd33a9da36ead9/qwen2.5-1.5b-instruct-q4_k_m.gguf",
            threads = 4, room = 4096, idle = 20, roomy = 11_000_000_000L)),
    Gemma(R.string.own_gemma, R.string.own_gemma_detail, WritingPrompt.Gemma,
        Language("gemma-4-e2b", 3106738272L, "740185b21d22ceb83a11c3aa62ad5842ef32c70f6096d756bbee85a1e4ec34b8",
            "unsloth/gemma-4-E2B-it-GGUF/resolve/0314792d7f1f7e229411f620751375812bb9faf2/gemma-4-E2B-it-Q4_K_M.gguf",
            threads = 4, room = 4096, idle = 15, roomy = Long.MAX_VALUE));

    val grammarOnly get() = this == Loqira
}
