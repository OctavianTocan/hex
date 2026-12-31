# Diagnostics that measure the speech engine actually selected

Blood STT is the standard source of these measurements when it is available for the standard model. The speed test now names the engine, measures a fresh model load separately from decode wall and process CPU time, and compares real Blood worker requests on the same bundled clip. It does not label a hypothetical ggml per-graph mode as Blood. Core sampling still reports where the workers were seen. The normal dictation records the chosen model, actual wall/CPU time and the language returned by Blood in that same decode; no probability or internal encoder/decoder split is claimed where the engine does not expose it.

The new first-line envelope travels only between the engine and Kotlin; all transcript text and timestamp lines remain in the body. `scripts/own/verify/blood_report.cpp` exercises the direct app-facing Blood door against the same file with and without that header, including the timed output, automatic language selection and repeated old-mode/new-mode switches. The `Ears.report` Kotlin cases exercise the actual parser and the declaration of a language only when it is in the app's allowed candidates. The offset model `blood_report.smt2` checks three algebraic obligations with an explicit negative witness; it does not prove acoustic correctness.

The native CPU replay used the bundled Whisper Tiny model and the same three generated PCM16 mono 16 kHz utterances from the earlier architecture test. One thread on Netcup's x86-64 CPU, same session and exact same weights for every compared output. All three plain/report and timestamp/report pairs matched exactly. Reverting to plain and back to report also matched. These are actual recognition mistakes, preserved for honest comparison:

| Clip | Text in both paths | Explicit language returned | Automatic among en/es/ro | Plain #1/#2 (ms) | Report #1/#2 (ms) |
| --- | --- | --- | --- | ---: | ---: |
| Bring the blue notebook to the meeting. | Bring the blue note with to the meeting. | en | en | 19326 / 18634 | 18997 / 18849 |
| Abre la ventana verde. | ¡A ver la ventana verde! | es | es | 1632 / 1660 | 1799 / 1636 |
| Aici este masa verde. | Aici este mas verde | ro | **en (wrong)** | 1681 / 1721 | 1658 / 1671 |

A half-second, 8,000-frame all-zero sample also returned empty text in every path, and an empty language field for both explicitly requested English and automatic recognition. The replay driver accepts that legitimate absence of a language, and prints the returned language rather than the requested one. On the host, each repeat took about 17 ms including detector work. No words or language confidence are invented for silence.

The Romanian automatic result is deliberately not corrected by a text guess. At this release the app's ordinary keyboard-language picker does not include Romanian; the engine's benchmark can use it explicitly. These times are from an isolated host CPU replay (not Android handset latency); they show that reading the metadata did not add another decoder pass, not a directional performance claim.

## Retirement remains conditional

The default diagnostic no longer runs the old speech model just to obtain timings; unused native pages are purged through the Blood JNI bridge after a real release. A legacy decoder is not eagerly loaded by cancellation before it has ever been used. Where Blood cannot be used, the existing explicit/recovery route remains. Do not remove the legacy recognition code until broader same-file model, recovery and real-device validation supports doing so. The `transcribe.cpp` speaker-diarization caller is still used by Meeting Recorder; losing it is not a valid way to retire an obsolete speech-recognition backend. Freya Miskal and text-to-speech are separate features.
