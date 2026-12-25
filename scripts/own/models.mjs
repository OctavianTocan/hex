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
  rows.push([id, name, file.bytes, file.sha256, `${file.repository}/resolve/${file.revision}/${file.file}`, languages.join(" "), errors, hint].join("\t"))
}
if (rows.length < 5) throw new Error("The Mac's list has changed its shape: only " + rows.length + " models read")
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
