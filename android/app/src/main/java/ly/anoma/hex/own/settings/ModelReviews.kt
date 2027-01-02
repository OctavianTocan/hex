package ly.anoma.hex.own

import ly.anoma.hex.R
import ly.anoma.hex.speech.ModelStore

/** Offline review v1, 2026-12-28. These snapshots are independent of the download
 * manifest. Update them only after reviewing the upstream version and conversion. */
internal enum class Purpose { Speech, Prediction, Phrase, Grammar, Rewrite }

internal data class Review(
    val purposes: Set<Purpose>, val id: String, val sha: String, val revision: String,
    val source: String, val release: String?, val use: Int? = null, val example: Int? = null
)

private val speech = setOf(Purpose.Speech)
private val writing = setOf(Purpose.Grammar, Purpose.Rewrite)
private val suggestions = setOf(Purpose.Prediction, Purpose.Phrase)
// The bundled fallback is built into the APK and has no selectable store or rank.
internal val bundledWhisper = Review(speech, "whisper-tiny.bin",
    "818710568da3ca15689e31a743197b520007872ff9576237bda97bd1b469c3d7", "5359861c739e955e79d9a303bcbc70fb988958b1",
    "https://openai.com/index/whisper/", "Whisper · 2022-09-21")

private val reviews = listOf(
    Review(speech, "ParakeetUnifiedEnglish",
        "4b50b6dd862bf6e346929aaf4f5eaacec003bfa3f56462d6c874b41ef2f38795", "7e948f21b7bdbac698d3318db9d350f1096f3b6c",
        "https://huggingface.co/nvidia/parakeet-unified-en-0.6b", "2026-04-07", R.string.use_parakeetunifiedenglish, R.string.example_parakeetunifiedenglish),
    Review(speech, "ParakeetV2",
        "f0d0e99cebb6d3b83f1f7069b82b5d3c2e39a54545b0da039cb4bafd9c4e5caa", "07cee0616125a08ef619729bb47f40ef747e4bc4",
        "https://huggingface.co/nvidia/parakeet-tdt-0.6b-v2", "2025-05-01", R.string.use_parakeetv2, R.string.example_parakeetv2),
    Review(speech, "ParakeetV3",
        "5859f77944efcd8eafa23a6350731960b2b55b2203df51f319665c807d802cc7", "85ac09ea12fc4b1112fa76810059364bc6adc9de",
        "https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3", "2025-08-14", R.string.use_parakeetv3),
    Review(speech, "Orukeet",
        "68cd64b2a6c3c747f0a9f109884ed75b277c266c0fb8e5888c5a9f4d824fb9f7", "c5511a3850fce1cbbfa5d94ef815966e1d99275f",
        "https://huggingface.co/oruk/orukeet", null, R.string.use_orukeet, R.string.example_orukeet),
    Review(speech, "FluidSpeechPro",
        "c3848e98e1c54add4ff425e183b1f8cdb2a54ba6d576d08b07a07855634d693c", "d59dc79f7e04715c5b0ba07f01106f71ebea97dc",
        "https://huggingface.co/FluidVoice-Labs/fluid-speech-pro", "2026-11", R.string.use_fluidspeechpro, R.string.example_fluidspeechpro),
    Review(speech, "WhisperLargeV3Turbo",
        "d5e65f2b0828802ae2c231673d31982cebe3a778c95d9494a9f3efee6bd17448", "d222c9f621c1128299248f2ded4d8a1820519780",
        "https://github.com/openai/whisper/discussions/2363", "2024-10-01", R.string.use_whisperlargev3turbo),
    Review(speech, "Qwen3Asr06B",
        "f081b2d5e23bd669d92cc331d722a8a0681943b8e6f34b48996fd5c319b5acd8", "e4e16599b900eb0cb36e524514756bb92eb092b7",
        "https://github.com/QwenLM/Qwen3-ASR", "2026-01-29", R.string.use_qwen3asr06b),
    Review(speech, "Qwen3Asr17B",
        "9a0d81792dfea2d5f278b8a63deb3ea6e02139ce42c2301f32ea19c4f77526b7", "0e0a596e3959c3f3f2ab7d443a5b6f0f4a4bba6f",
        "https://github.com/QwenLM/Qwen3-ASR", "2026-01-29", R.string.use_qwen3asr17b),
    Review(speech, "QwenCleoAsr17B",
        "43bae9d5d7a26684b4a0faf1abc6e872b5825cc9147dbb7200da9ff4c5d12f87", "08c66976a0496e1e3f1a88965eea123631e634fa",
        "https://huggingface.co/mohammedaly22/QwenCleo-ASR", null, R.string.use_qwencleoasr17b),
    Review(speech, "IvritWhisperLargeV3Turbo",
        "23756afa3d3c52cd3cb55e259c8373373eba6d19c3858a67531ba2772b7f272f", "a12befaff80add995ac6a8fe10cbb7f38438c7b5",
        "https://huggingface.co/ivrit-ai/whisper-large-v3-turbo", null, R.string.use_ivritwhisperlargev3turbo),
    Review(speech, "CohereTranscribe",
        "931916663432fd895423a4291a8400221802b288967ca2d435fc5e3141c9e71e", "dfa4adebb64f3076b7b6b90b721275cc069cb421",
        "https://cohere.com/blog/transcribe", "2026-03-26", R.string.use_coheretranscribe),
    Review(speech, "CohereTranscribe2",
        "5541edf296d1c2eac72aa299d653ad750dc1161c8986e1a3df560c3f1507d9ca", "c5ee570b152bafdede71a08da15a10526d889209",
        "https://cohere.com/blog/transcribe-2", "2026-12-07", R.string.use_coheretranscribe2),
    Review(speech, "CohereTranscribe2Nano",
        "2afb16bce03e75f2c25aefc3dbc0eaba8734a98a6ddb3bba50147d6b6fcbcd89", "e964315c3683c5c767418452ccce0819f455ac11",
        "https://cohere.com/blog/transcribe-2", "2026-12-07", R.string.use_coheretranscribe2nano),
    Review(speech, "KoAsrNano450M",
        "6d622caeccf1562ae0ba5a58f62c0210abed43f0be16b093015fbf25ab18c93d", "f052263e538c844f503483e1acc9aaec262c75d9",
        "https://huggingface.co/minpeter/koasr-nano-450m", null, R.string.use_koasrnano450m),
    Review(speech, "UnderdogBark3Pro",
        "472d151cc1546bd30629c4c25df3a8e555e8990845843ddafe76800c640e9865", "5c10586263806666c0a8b4905a3346a7c679803e",
        "https://huggingface.co/LoyalAI/Underdog-Bark-3.0-Clean", null, R.string.use_underdogbark3pro, R.string.example_underdogbark3pro),
    Review(speech, "UnderdogBark3Clean",
        "42ec2f70a3d14842e322391baf5186b2829f271cc7e396aed25580135ae46fae", "868701fd53d62c59d759ed1d79e095118f3fa7b9",
        "https://huggingface.co/LoyalAI/Underdog-Bark-3.0-Clean", null, R.string.use_underdogbark3clean, R.string.example_underdogbark3clean),
    Review(speech, "ParakeetUltra",
        "007a59761e9258779f189df396b50d12b83bb5b79e66df4b955c230d2f2a0a59", "a1539be1b849ea7463b88343e5277b373d0c4ea9",
        "https://moondream.ai/blog/introducing-parakeet-redux-and-ultra", "2026-09-22", R.string.use_parakeetultra),
    Review(speech, "Nemotron35Asr",
        "b94545b313b3223fda7b2857a52681da813935c2127643d1e9ff0c23d988089c", "53ce288f69326b415aeef030cfcb02a08a8096dd",
        "https://huggingface.co/nvidia/nemotron-3.5-asr-streaming-0.6b", "2026-06-04", R.string.use_nemotron35asr),
    Review(speech, "GigaAmV3",
        "78d63b47723b7f8d78c6113a6ef983b5a86e2a86f6c273e1f5cb6967b1c4467a", "3efd5b39882ceadca5570a8fb9fa1a2c801d6d6d",
        "https://github.com/salute-developers/GigaAM", null, R.string.use_gigaamv3),
    Review(speech, "NbWhisperMedium",
        "18733de634af639a43b0f8c5f5a2ea0920de4c5b32a5570ec130981581c0e5e7", "0ed074d5985bd56ca4140159a9dbffbc3fb5117e",
        "https://huggingface.co/NbAiLab/nb-whisper-medium", null, R.string.use_nbwhispermedium),
    Review(speech, "KbWhisperMedium",
        "7f8762e0ade9e0073674c0d5acae942a0b1ea98add9baa008ee89c94eaba43d0", "0abe10b9d7f75d0902656e5c06c5c4d549604dc5",
        "https://huggingface.co/KBLab/kb-whisper-medium", null, R.string.use_kbwhispermedium, R.string.example_kbwhispermedium),
    Review(speech, "GraniteSpeech5",
        "f3efdc05b85b3a764bb5bb7022e69f61cafcecc11605c881c6396a6ed07ec91b", "62f64d9d5ad35989b06caf199cafe7155944a22b",
        "https://huggingface.co/ibm-granite/granite-speech-5.0-470m-turboctc", "2026-10-21", R.string.use_granitespeech5),
    Review(speech, "GraniteSpeech5Q4KM",
        "959646de88d43100a82459da1c0c9d3a2b1a7536b54338b9c4fc9535bdb30970", "88845afaa7beadca4b9ec545df0dd7332349ab88",
        "https://huggingface.co/vladers/granite-speech-5.0-470m-turboctc-GGUF", "2026-10-21", R.string.use_granitespeech5q4),
    Review(speech, "Kirinki110M",
        "804314144e0d156af1bf0541c4fa40db844a86e979e65070d071a9d0713051a4", "8ac5740cafdc1a3b3dbb1d7af26cead32ed9e716",
        "https://huggingface.co/FeanorLabs/Kirinki-110M", null, R.string.use_kirinki110m, R.string.example_kirinki110m),
    Review(speech, "MiskalEnglish",
        "4e33219daf775b16fc2ea7decd5d8c689e833d67d9ad525382e9876e75b1030e", "498b3147c4750e775a09d7de59778cbc600a9b82",
        "https://huggingface.co/freyavoice/miskal-en", null, R.string.use_miskalenglish, R.string.example_miskalenglish),
    Review(suggestions, "lfm2.5-230m",
        "e75f83268de11b2a1bcfab5f3b5c5c0c97569ddbbc0990aad88437e45b8ba292", "03502067c64ce32ac4fe87b0cec0310a1a13d3e9",
        "https://www.liquid.ai/blog/lfm2-5-230m", "2026-06-25"),
    Review(writing, "qwen3.5-0.8b",
        "bd258782e35f7f458f8aced1adc053e6e92e89bc735ba3be89d38a06121dc517", "6ab461498e2023f6e3c1baea90a8f0fe38ab64d0",
        "https://github.com/QwenLM/Qwen3.5", "2026-03-02"),
    Review(setOf(Purpose.Grammar), "loqira-gec",
        "893f573db88f587e823b66847e06049cdb3029eff6177d92f6577179f7178871", "ced469768d40dffc899fe459efb66a4a07aeabee",
        "https://huggingface.co/loqira/Qwen3.5-0.8B-GEC-KAZ-RUS-ENG", null),
    Review(writing, "lfm2.5-1.2b",
        "bb741ebb106d543e9de114b843a3d3d73d51c74b5801e69da2abde821a0cb3e1", "8ed288026e23958ad9dfa92d53ed773a8eee7125",
        "https://huggingface.co/LiquidAI/LFM2.5-1.2B-Instruct", null),
    Review(writing, "lfm3-1.7b",
        "43a7d09a0e9cba91b63eb7052488b9564569bddfd65754d2e426465e572a7452", "cd0c74c575b5c416f3011b5b4c298077f26ca8c2",
        "https://www.liquid.ai/blog/lfm3", "2026-10-27"),
    Review(writing, "qwen3-1.7b",
        "b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897", "d7f544eead698dbd1f15126ef60b45a1e1933222",
        "https://qwenlm.github.io/blog/qwen3/", "2025-04-29"),
    Review(writing, "qwen2.5-1.5b",
        "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e", "91cad51170dc346986eccefdc2dd33a9da36ead9",
        "https://qwenlm.github.io/blog/qwen2.5/", "2024-09-19"),
    Review(writing, "gemma-4-e2b",
        "740185b21d22ceb83a11c3aa62ad5842ef32c70f6096d756bbee85a1e4ec34b8", "0314792d7f1f7e229411f620751375812bb9faf2",
        "https://blog.google/innovation-and-ai/technology/developers-tools/gemma-4/", "2026-04-02"),
    Review(speech, "whisper-small",
        "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb", "5359861c739e955e79d9a303bcbc70fb988958b1",
        "https://openai.com/index/whisper/", "Whisper · 2022-09-21"),
    Review(speech, "parakeet-tdt_ctc-110m",
        "7dd44c74a331d788a4e5f8b16913b3feb29ced22cf5613aad0e0f6cd30516296", "1c3f0d5378fdd358905cc410a93ed9e64f52d170",
        "https://huggingface.co/nvidia/parakeet-tdt_ctc-110m", null, example = R.string.example_fast),
).associateBy { it.id }

internal fun review(task: Purpose, id: String, store: ModelStore) = reviews[id]?.takeIf {
    task in it.purposes && store.matchesPin(it.sha, it.revision)
}

/** The order and denominator belong to one comparison. Never renumber a
 * filtered subset or substitute a new conversion into an old comparison. */
internal data class Study(val language: String, val title: Int, val conditions: Int, val source: String, val wer: Map<String, String>) {
    fun current(models: List<Model>) = wer.keys.all { id ->
        models.find { it.id == id }?.let { review(Purpose.Speech, id, it.store) } != null
    }
}

internal val studies = listOf(
    Study("en", R.string.guide_english, R.string.guide_asr, "https://huggingface.co/CohereLabs/cohere-transcribe-2.0",
        linkedMapOf("CohereTranscribe2" to "4.97", "CohereTranscribe2Nano" to "5.77",
            "Qwen3Asr17B" to "6.15", "ParakeetUltra" to "6.56", "CohereTranscribe" to "6.72",
            "ParakeetV3" to "6.95", "Qwen3Asr06B" to "7.07")),
    Study("es", R.string.guide_spanish, R.string.guide_fleurs, "https://huggingface.co/moondream/parakeet-ultra",
        linkedMapOf("ParakeetUltra" to "2.72", "ParakeetV3" to "3.12"))
)
