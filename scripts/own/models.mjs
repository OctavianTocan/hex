// Writes Android's list of speech models from the Mac app's own (src/transcription), so a pull from upstream brings
// its new models along. Run: node scripts/own/models.mjs
import { readFileSync, writeFileSync } from "node:fs"
import { fileURLToPath } from "node:url"

const root = fileURLToPath(new URL("../../", import.meta.url))
const read = (name) => readFileSync(`${root}src/transcription/${name}.rs`, "utf8")
const artifacts = read("artifacts")
const definitions = read("definitions")

// The engine's families that listen to a whole recording at once. A phone downloads a model of any size; whether it has the
// memory to run it is looked at when it is to listen (OwnSpeech.fits).
const FAMILIES = new Set(["parakeet", "whisper", "qwen3_asr", "cohere_asr", "cohere_v2", "gigaam", "granite_speech5_ctc"])

const files = new Map()
for (const [, name, body] of artifacts.matchAll(/const (\w+): GgufArtifact = GgufArtifact \{([\s\S]*?)\n\};/g)) {
  const text = (key) => body.match(new RegExp(`\\b${key}:[^"]*"([^"]+)"`))?.[1]
  files.set(name, {
    file: text("filename"), revision: text("revision"), repository: text("repository"),
    sha256: text("sha256"), family: text("architecture"),
    bytes: Number(body.match(/bytes: ([\d_]+)/)?.[1].replaceAll("_", "")),
  })
}
const lists = new Map()
for (const [, name, body] of (artifacts + definitions).matchAll(/const (\w+_LANGUAGES): &\[&str\] = &\[([\s\S]*?)\];/g))
  lists.set(name, [...body.matchAll(/"([^"]+)"/g)].map((m) => m[1]))

// What each error rate was measured on (model_benchmarks.rs). A figure whose test wasn't recorded has no dataset.
const benchmarks = read("model_benchmarks")
const records = new Map([...benchmarks.matchAll(/const (\w+): BenchmarkRecord = BenchmarkRecord \{([\s\S]*?)\n\};/g)].map(([, name, body]) => [name, body]))
const field = (name, key) => {
  const body = records.get(name) ?? ""
  const plain = body.match(new RegExp(`\\b${key}: (?:Some\\()?(?:ErrorMetric::)?"?([^",)]+)`))?.[1]
  const [, metric, , language] = body.match(/unrecorded\(ErrorMetric::(\w+), ([\d.]+), "(\w+)"\)/) ?? []
  return plain ?? { metric, language }[key] ?? (body.match(/\.\.(\w+_RECORD)/) ? field(body.match(/\.\.(\w+_RECORD)/)[1], key) : undefined)
}
const measured = new Map([...benchmarks.matchAll(/TranscriptionModelId::(\w+) => Some\((\w+)\)/g)].map(([, id, name]) => [id, name]))

const rows = []
const left = []
for (const [, body] of definitions.matchAll(/\n    ModelDefinition \{([\s\S]*?)\n    \},/g)) {
  const id = body.match(/TranscriptionModelId::(\w+)/)?.[1]
  const name = body.match(/name: text\("([^"]+)"\)/)?.[1]
  const file = files.get(body.match(/gguf\(&(\w+)\)/)?.[1])
  const spoken = body.match(/languages: languages\(([\s\S]*?)\),/)?.[1] ?? ""
  const languages = lists.get(spoken.trim()) ?? [...spoken.matchAll(/"([^"]+)"/g)].map((m) => m[1])
  if (!id || !name || !file?.sha256 || !file.bytes || !languages.length) { left.push(`${name ?? id}: not a single file`); continue }
  if (!FAMILIES.has(file.family)) { left.push(`${name}: ${file.family}`); continue }
  const errors = body.match(/word_error_rate: Some\(([\d.]+)\)/)?.[1] ?? ""
  const hint = /accepts_language_hint: true/.test(body) ? "hint" : ""
  const record = measured.get(id)
  // How many seconds of speech it writes in one, on a computer nobody recorded: good for comparing models, not for a phone.
  const speed = body.match(/realtime: "~?(\d+)x"/)?.[1] ?? ""
  const test = errors ? [record ? field(record, "language") : "en", (record && field(record, "dataset")) ?? "", (record && field(record, "metric")) === "Cer" ? "letters" : "words"] : ["", "", ""]
  rows.push([id, name, file.bytes, file.sha256, `${file.repository}/resolve/${file.revision}/${file.file}`, languages.join(" "), errors, hint, speed, ...test].join("\t"))
}
if (rows.length < 5) throw new Error("The Mac's list has changed its shape: only " + rows.length + " models read")
// Telegram's TinyASR isn't on the Mac: one small pack per group of languages Android dictates, on Blood STT alone (Ears.kt).
const TINY = "TelegramMessenger/TinyASR/resolve/0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239/models"
for (const [id, name, bytes, sha256, file, languages] of [
  ["EnEsItPt", "English, Spanish, Italian, Portuguese", 32201841, "7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20", "en-es-it-pt", "en es it pt"],
  ["FrDe", "French, German", 32274593, "bad824503ae2250abab9004e36e863746e540209e01200a2294314e185a6b226", "fr-de", "fr de"],
  ["Nordic", "Dutch, Swedish, Norwegian", 38278216, "f3953e13b986071c11fc333ae6d9ca973fc0a67e9364fb5203e4ac7082e8d234", "nl-sv-no-da-is-af", "nl sv no da is af"],
  ["EnRuUk", "English, Russian, Ukrainian", 33400935, "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53", "en-ru-uk", "en ru uk"],
  ["PlCsSk", "Polish", 31813763, "66ecf9a7b787e9dc77e8b1eb56357e38f309101ea8c531825b34961f8da891fd", "pl-cs-sk", "pl cs sk"],
  ["HuFiEt", "Hungarian", 37774766, "1a9748a89206e1dd0d34111d36e9c26e6ce81118da9258287601adcaaebca353", "hu-fi-et", "hu fi et"],
  ["TrAz", "Turkish", 31313496, "8c24de3262e4615cb0734a32be7ebf9e48eaddf60d9a9bfd4f95d16bb0691a78", "tr-az", "tr az"],
  ["Zh", "Chinese", 37248428, "533cd1ccf30fc6f4e0308dfa81f80f0323bacc51a927c1850a24e7a8e176bb59", "zh", "zh"],
  ["IdMs", "Indonesian", 31307736, "5f4dc3a9a59b4ffbac3dfcef3cbd487c1859cb3967f38c1400e7a85230ae7eac", "id-ms", "id ms"],
  ["Ar", "Arabic", 31288180, "ab77dcb6a17fd2b4b0d0ecf1534f6b1147ab28dbabcd6e5a4c4340bdd5eeb4e3", "ar", "ar"],
  ["He", "Hebrew", 37799563, "dcda824d137c690816796803af6dfccaab82beb3a1d9387e446803b12aa2d365", "he", "he"],
  ["El", "Greek", 35845004, "d3f8672c1908d2bcc34c92ee33b32ea89deea0c0e94559b923d5b4a7f3cc2361", "el", "el"],
]) rows.push([`TinyAsr${id}`, `TinyASR · ${name}`, bytes, sha256, `${TINY}/${file}.tzf.gz`, languages, "", "hint", "", "", "", ""].join("\t"))
// Kirinki isn't on the Mac either, and nobody publishes it in our engine's format: we converted it and quantized it to 8 bits.
// "own:" is a file on our update server (Models.kt), kept under the revision it was made from.
rows.push(["Kirinki110M", "Kirinki 110M", 135373440, "804314144e0d156af1bf0541c4fa40db844a86e979e65070d071a9d0713051a4",
  "own:models/kirinki-110m/resolve/8ac5740cafdc1a3b3dbb1d7af26cead32ed9e716/kirinki-110m-Q8_0.gguf", "en", "", "", "", "", "", ""].join("\t"))
// Freya's Miskal, the smallest of all, on its own engine (Freya.kt). What it needs beside this file is in the app.
rows.push(["MiskalEnglish", "Freya Miskal", 5854208, "4e33219daf775b16fc2ea7decd5d8c689e833d67d9ad525382e9876e75b1030e",
  "freyavoice/miskal-en/resolve/498b3147c4750e775a09d7de59778cbc600a9b82/miskal-en.fry", "en", "", "", "", "", "", ""].join("\t"))
// Models that our engine can run and the Mac doesn't offer: small ones, and better ones for Spanish or Romanian. Each was opened with
// the pinned engine and read 24 clear and 10 noisy FLEURS clips a language on a computer (audit in design/android-models.md).
for (const [id, name, bytes, sha256, file, languages, hint, test] of [
  ["GigaAmMultilingual", "GigaAM Multilingual v2", 465101952, "787de12c943d14c947376447260da75272e92a1ff3eb981203b3985fb82379b6", "handy-computer/gigaam-multilingual-v2-e2e-rnnt-gguf/resolve/900498822f139362454a97a487a9e9778ca57b01/gigaam-multilingual-v2-e2e-rnnt-Q4_K_M.gguf", "ru en kk ky uz be fr es ba ka hy ro tk az tg de it nl pl pt tt", ""],
  // Full 2.15B cohere_v2 variants from verified upstream metadata and supported types; not locally decoded. Original ID stays Q8_0.
  ["CohereTranscribe2Q4KM", "Cohere Transcribe 2 · Q4_K_M", 1404711296, "27ce7f9d9a69bf00353e8d69a17a4a79f070fad993a3e836ab76514589da8890", "handy-computer/cohere-transcribe-2.0-gguf/resolve/c5ee570b152bafdede71a08da15a10526d889209/cohere-transcribe-2.0-Q4_K_M.gguf", "en fr de es it pt nl pl el ar ja zh vi ko", "hint", ["1.38", "LibriSpeech test-clean"]],
  ["CohereTranscribe2Q5KM", "Cohere Transcribe 2 · Q5_K_M", 1660023168, "dc4636fdfaee6f073eedc9f596277571b0d8ae978d5cb350aea1b68f9b1d6c72", "handy-computer/cohere-transcribe-2.0-gguf/resolve/c5ee570b152bafdede71a08da15a10526d889209/cohere-transcribe-2.0-Q5_K_M.gguf", "en fr de es it pt nl pl el ar ja zh vi ko", "hint", ["1.36", "LibriSpeech test-clean"]],
  ["CohereTranscribe2Q6K", "Cohere Transcribe 2 · Q6_K", 1838045568, "917dce43b6fa76512bb33d1beb80b67e626e578b0fb7791639bf3de2ffb08f09", "handy-computer/cohere-transcribe-2.0-gguf/resolve/c5ee570b152bafdede71a08da15a10526d889209/cohere-transcribe-2.0-Q6_K.gguf", "en fr de es it pt nl pl el ar ja zh vi ko", "hint", ["1.37", "LibriSpeech test-clean"]],
  ["CohereTranscribe2Mixed", "Cohere Transcribe 2 · Q8/Q4 FFN", 1644573056, "9b35f7df94743346619d7af2b80ef3475e0b446ba600a197f3c3ec48564a59b3", "Haki0x/cohere-transcribe-2.0-GGUF/resolve/6116912e38eeb11eca8382fa44f57417b4bddfa2/cohere-transcribe-2.0-Q8_0-FFN-Q4_K.gguf", "en fr de es it pt nl pl el ar ja zh vi ko", "hint", ["1.32", "LibriSpeech test-clean (200 clips; Haki0x)"]],
  ["CohereTranscribe2NanoSmall", "Cohere Transcribe 2 Nano, small", 334728224, "96685bb54510d43e6cd7c729d02931a232466721cc4de3cec5d5d4f3438bcf81", "handy-computer/cohere-transcribe-2.0-nano-gguf/resolve/e964315c3683c5c767418452ccce0819f455ac11/cohere-transcribe-2.0-nano-Q4_K_M.gguf", "en fr de es it pt nl pl el ar ja zh vi ko", "hint"],
  ["Canary180M", "Canary 180M Flash", 218447648, "f942ab746040b531a29ab78ca3afc8dc9564efd8e4c942b5541e53644be9c408", "handy-computer/canary-180m-flash-gguf/resolve/8b01fc77ac169a0a05c5c0332bbfe54acf65c26f/canary-180m-flash-Q8_0.gguf", "en de es fr", "hint"],
  ["Canary1BV2", "Canary 1B v2", 735476448, "49e0a67e219bec95a254c2348460b6350e75a7ac6f93a131e48244b4c7cb53b9", "handy-computer/canary-1b-v2-gguf/resolve/692af661b140183b60e44f55ad03c59e1e77d078/canary-1b-v2-Q4_K_M.gguf", "bg hr cs da nl en et fi fr de el hu it lv lt mt pl pt ro ru sk sl es sv uk", "hint"],
  ["NemotronUnified", "Nemotron Labs Unified", 485229440, "60135c7fea8cfcce6df60da3edfc2de7cd372238b6dc32f8308d1e1b78eb3e21", "handy-computer/nemotron-labs-unified-asr-0.6b-gguf/resolve/b4e9896606dea32ab54d35ad8751e54864fb1af2/nemotron-labs-unified-asr-0.6b-Q4_K_M.gguf", "bg hr cs da nl en et fi fr de el hu it lv lt mt pl pt ro ru sk sl es sv uk", ""],
  ["ParakeetV3Small", "Parakeet v3, small", 485425504, "b68557be1e3c40207fd7c4bd9d63f1d3316b963f15325bfb0cc16a8bb0ffd181", "handy-computer/parakeet-tdt-0.6b-v3-gguf/resolve/d8d8c32cb2017c57e5307767343e97870f8a7f53/parakeet-tdt-0.6b-v3-Q4_K_M.gguf", "bg hr cs da nl en et fi fr de el hu it lv lt mt pl pt ro ru sk sl es sv uk", ""],
  ["MoonshineBase", "Moonshine Base", 77476480, "7f0027dfd857d310b63a85ef57cadf183da712cc374f85a648f8bc18aaa2efc8", "handy-computer/moonshine-base-gguf/resolve/124f8cf8d3c1c56ad0f6ebc44aaafc0622e62d97/moonshine-base-Q8_0.gguf", "en", ""],
  ["MoonshineMedium", "Moonshine Medium", 295793568, "f7c9564249b508f6012927ec4f9e536087da53a7047f858ca9975bea5f75299e", "handy-computer/moonshine-streaming-medium-gguf/resolve/56302cde2ae162d1357a833d91775bcd06e91e1b/moonshine-streaming-medium-Q8_0.gguf", "en", ""],
  ["MoonshineTiny", "Moonshine Tiny", 35466912, "2fd348d7b38f97d309cc3ec6848f3f57f537b80244950f07d2637e463f95a3a1", "handy-computer/moonshine-tiny-gguf/resolve/c71a93b8f1cb2b7f7336f31bb54bc96960c16f41/moonshine-tiny-Q8_0.gguf", "en", ""],
  ["MoonshineSmall", "Moonshine Small", 198506848, "d03670f69629b649085d0f44a63d97668b4119117cc9611a4e4ad94341713dfc", "handy-computer/moonshine-streaming-small-gguf/resolve/e53f28b0cb90308390c852068b950a1aadd238b0/moonshine-streaming-small-Q8_0.gguf", "en", ""],
  ["SenseVoiceSmall", "SenseVoice Small", 252684608, "6c759ee4c9748c9b3f7a5a60ca74f0f7e685fb9d45d1378fce7cfd62f59adf29", "handy-computer/SenseVoiceSmall-gguf/resolve/ff8f085a8fa2e5ccae0e849ef19ebc6dc18e608b/SenseVoiceSmall-Q8_0.gguf", "zh yue en ja ko", ""],
  // Independently decoded with the shipped Blood STT host build. Older Android transcribe.cpp is Parakeet-only.
  ["GraniteSpeech5Q4KM", "Granite Speech 5.0 · Q4_K_M", 279170720, "959646de88d43100a82459da1c0c9d3a2b1a7536b54338b9c4fc9535bdb30970", "vladers/granite-speech-5.0-470m-turboctc-GGUF/resolve/88845afaa7beadca4b9ec545df0dd7332349ab88/granite-speech-5.0-470m-turboctc-Q4_K_M.gguf", "en fr de es pt it ja", "", ["1.33", "LibriSpeech test-clean subset (2,210 clips; Vladers)"]],
  ["GraniteSpeech5English", "Granite Speech 5.0, English", 505606496, "0408fe0b33be19af5be423d8ba6b43768608b6f065e1ac97b78c84b55c140738", "handy-computer/granite-speech-5.0-470m-turboctc-gguf/resolve/0cf5be9f4bcd479989e6a24d142094d34d552daa/granite-speech-5.0-470m-turboctc-Q8_0.gguf", "en", ""],
  ["NemotronStreamingEnglish", "Nemotron Streaming English", 475436032, "dc959ca31499b114e395c44eb4f0778968f20e5cfb03305a08a39925b2da8e1e", "handy-computer/nemotron-speech-streaming-en-0.6b-gguf/resolve/7df420cc3fb915a3b334560dac712af44fc41ef5/nemotron-speech-streaming-en-0.6b-Q4_K_M.gguf", "en", ""],
  ["Qwen3Asr06BSmall", "Qwen3-ASR 0.6B, small", 589560480, "5b58f32a58ffa2c8783e0b0963485623e286e6272d953dfc9e28bc3447dee0c0", "handy-computer/Qwen3-ASR-0.6B-gguf/resolve/7e7c69a577fa2725dfedbe34b5e999336e30a19b/Qwen3-ASR-0.6B-Q4_K_M.gguf", "zh en yue ar de fr es pt id it ko ru th vi ja tr hi ms nl sv da fi pl cs fil fa el ro hu mk", "hint"],
  ["Parakeet11BEnglish", "Parakeet 1.1B English", 825248000, "5c27d9289e23019c459b1cef87baa5b672343733ccd3762796e68aec447169cd", "handy-computer/parakeet-tdt_ctc-1.1b-gguf/resolve/3c3c2d921217597c4b3027e4012b524bad9c8bdc/parakeet-tdt_ctc-1.1b-Q4_K_M.gguf", "en", ""],
  ["Canary1BFlash", "Canary 1B Flash", 677141344, "ba671f83391f22e81bb62b5d3a941d38afef7c14e56cbf24fbb455ca7de81f7a", "handy-computer/canary-1b-flash-gguf/resolve/c1a2a0729e7fe5c0ac99b5919fe274930b1b0793/canary-1b-flash-Q4_K_M.gguf", "en de es fr", "hint"],
  ["WhisperLargeV3TurboSmall", "Whisper large-v3-turbo, small", 536069696, "c6e172d0074f0fa9440b88247854b50643cd4bb58b8515c797bbed16d858c7df", "handy-computer/whisper-large-v3-turbo-gguf/resolve/18ada752005f5fddef499256f9a458d0b37a203a/whisper-large-v3-turbo-Q4_K_M.gguf", "*", "hint"],
  ["WhisperLargeV3", "Whisper large-v3", 997303008, "6fe933811cec4cd3159debc46520ecd3aac6c7e322ece2ac61fcfdab184e1fe0", "handy-computer/whisper-large-v3-gguf/resolve/274ad1d1cf680b7ee53cc70f78461394cd3a344b/whisper-large-v3-Q4_K_M.gguf", "*", "hint"],
  ["GraniteSpeech412B", "Granite Speech 4.1 2B", 1602904896, "c63e6d7e2f4811a732f3870b48d122e38d5d19c6b60c9c0eee731b2be911916c", "handy-computer/granite-speech-4.1-2b-gguf/resolve/6c6a92dfc36d2b9eda767ef2fb2320237672c4b6/granite-speech-4.1-2b-Q4_K_M.gguf", "en fr de es pt ja", "hint"],
  ["CanaryQwen25B", "Canary-Qwen 2.5B", 1737575808, "db5162229d6fa22597d06a613bd9b543eddb3ee02e6afc5e759120fde02bebf7", "handy-computer/canary-qwen-2.5b-gguf/resolve/a4480da236b7d99d7a12186868de021ef4ff5ced/canary-qwen-2.5b-Q4_K_M.gguf", "en", "hint"],
  ["Voxtral3B", "Voxtral Mini 3B", 2984721056, "3a6717aa8f8989108d260cbd237584289eec43cc987e10133c33643515936205", "handy-computer/Voxtral-Mini-3B-2507-gguf/resolve/3d4e8e74a2ada47b400b2957575b2a9c058efe80/Voxtral-Mini-3B-2507-Q4_K_M.gguf", "en es fr pt hi de nl it", "hint"],
]) rows.push([id, name, bytes, sha256, file, languages, test?.[0] ?? "", hint, "", test ? "en" : "", test?.[1] ?? "", test ? "words" : ""].join("\t"))
const out = `${root}android/app/src/main/assets/models/own.txt`
writeFileSync(out, rows.join("\n") + "\n")
console.log(`${rows.length} models written. Left out:\n  ${left.join("\n  ")}`)

// Which models the Mac app advises for each language Android dictates, best first (choices_for_runtime): "es", then
// "ParakeetV3 Recommended", and so on. "auto" is Automatic listening for the language.
const spoken = readFileSync(`${root}android/app/src/main/java/ly/anoma/hex/speech/SpeechOptions.kt`, "utf8")
const codes = [...spoken.slice(spoken.indexOf("enum class DictationLanguage")).matchAll(/\b[A-Z]\w+\("([a-z]{2})", "/g)].map((m) => m[1])
const table = read("models").match(/let choices: [^=]*= match language \{([\s\S]*?)\n    \};/)?.[1] ?? ""
const arms = [...table.matchAll(/^        (\S[^\n]*?) =>\s*(?:\{\s*)?&\[([\s\S]*?)\](?:,|\s*\})/gm)].map(([, when, body]) => {
  const named = [...when.matchAll(/"([^"]+)"/g)].map((m) => m[1])
  const list = when.match(/if (\w+)\.contains/)?.[1]
  return {
    takes: (code) => when === "_" || (when === "AUTO_LANGUAGE" ? code === "auto" : list ? lists.get(list)?.includes(code) : named.includes(code)),
    choices: [...body.matchAll(/\((\w+), (\w+)\)/g)].map(([, id, badge]) => `${id} ${badge}`),
  }
})
const known = new Set(rows.map((row) => row.split("\t")[0]))
const advice = ["auto", ...codes].map((code) =>
  [code, ...(arms.find((arm) => arm.takes(code))?.choices ?? []).filter((choice) => known.has(choice.split(" ")[0]))])
if (codes.length < 10 || advice.some((line) => line.length < 2)) throw new Error("The Mac's advice has changed its shape")
writeFileSync(`${root}android/app/src/main/assets/models/advice.txt`, advice.map((line) => line.join("\t")).join("\n") + "\n")
