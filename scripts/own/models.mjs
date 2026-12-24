// Writes Android's list of speech models from the Mac app's own (src/transcription), so a pull from upstream brings
// its new models along. Run: node scripts/own/models.mjs
import { readFileSync, writeFileSync } from "node:fs"
import { fileURLToPath } from "node:url"

const root = fileURLToPath(new URL("../../", import.meta.url))
const read = (name) => readFileSync(`${root}src/transcription/${name}.rs`, "utf8")
const artifacts = read("artifacts")
const definitions = read("definitions")

// A model lives in memory whole while it listens. Above this a phone would close it, or everything else.
const LARGEST = 900_000_000
// The engine's families that run on a phone's processor from start to end of a recording.
const FAMILIES = new Set(["parakeet", "whisper", "qwen3_asr", "cohere", "cohere_v2", "gigaam"])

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
  if (file.bytes > LARGEST) { left.push(`${name}: ${Math.round(file.bytes / 1e6)} MB`); continue }
  if (!FAMILIES.has(file.family)) { left.push(`${name}: ${file.family}`); continue }
  const errors = body.match(/word_error_rate: Some\(([\d.]+)\)/)?.[1] ?? ""
  const hint = /accepts_language_hint: true/.test(body) ? "hint" : ""
  rows.push([id, name, file.bytes, file.sha256, `${file.repository}/resolve/${file.revision}/${file.file}`, languages.join(" "), errors, hint].join("\t"))
}
if (rows.length < 5) throw new Error("The Mac's list has changed its shape: only " + rows.length + " models read")
const out = `${root}android/app/src/main/assets/models/own.txt`
writeFileSync(out, rows.join("\n") + "\n")
console.log(`${rows.length} models written. Left out:\n  ${left.join("\n  ")}`)
