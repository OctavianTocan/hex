# Blood STT in h4x

From https://github.com/forktheseguys/blood-stt at `5c70afacc55d8e1ecfcc932de71646c5c40f0d4b`, Apache License 2.0 (`LICENSE`, `NOTICE`, `THIRD-PARTY.md`).
Left out: its command's tests, tools, examples and pictures. `scripts/own/ears.sh` compiles it and `scripts/own/build.sh` packs it; a
build with Gradle alone comes without it (`BuildConfig.EARS`). In the app it is `own/speech/Ears.kt`, behind a switch on the model page; TinyASR's models always run on it.

Changed by h4x on 30 December 2026:

- `ears/stop.blood` is new, and every engine asks it between layers and between pieces of words: a decode can be left halfway.
- `ears/door.blood`, `app/`: new. One call holds an open model and asks the app for each recording. `app/bridge.cpp` is Android's side.
- `ears/whole.blood`: a voice without words is not heard a second time (`SKIPPED`). Meetings may want that back. The voice detector gets a
  quiet recording made louder (`louder`), the models don't: at -30 dB it missed 4 of 12 recordings, and now none.
- `ears/large.blood`: no silence is put before a recording under 3 s (`BRIEF`): Parakeet v3 lost short words behind it.
- `ears/canary.blood`: Canary 180M Flash, whose writer is wider than its encoder.
- `ears/fast.blood`: Parakeet 1.1B, which hears about 10 s to each side (`left`, `right`), and Nemotron Labs Unified, which is told the
  language by a mark beside each of the encoder's rows (`Tongue`), and the streaming Nemotrons, whose steps only look back (`late`). They
  get no silence before a voice (`live`), which made them miss words.
- `ears/graph.blood`: new. The user's own words for TinyASR, in its search, as in the older engine (`context.rs`). `Guesser.among` in
  `ears/lid.blood` says which of the languages of a pack is spoken.
- `ears/linear.blood`: tables of 4 bits hold what is taken away from a weight beside its scale, both in 16 bits, and use it in the same
  sum: before it was a table of its own that one thread went through at every step.
- `ears/hints.blood`: new. The user's own words, for Parakeet by their pieces and for Whisper as words said before. After transcribe.cpp's rules.
- `ears/langs.blood` and the engines: without a language they can choose among a few instead of all.
  Whisper stays with the first of them unless another is likely enough (`sure` in `ears/whisper.blood`, which says how that was counted).
- `ears/whisper.blood`: translation into English, and a second hearing without the user's words when they led it astray (`misled`).
  A word or two get more silence after them (`rest_of`): without, Whisper Small said them several times.
  The large ones get all of their 30 s: with less they made up sentences behind a noisy voice.
- `ears/giga.blood`: new. GigaAM's two encoders, the Russian one and the one of many languages, before the writer Parakeet has.
- `ears/hark.blood`: new. FireRedVAD, asked before a Whisper or one of the language models writes: Silero takes music for a voice, and they then
  make words up ("Thank you."). The others write nothing for music and don't ask. It wants a tenth of a second of voice (`LASTS`).
- `ears/sense.blood`, `ears/granite.blood`, `ears/moonshine.blood`: new. SenseVoice, Granite Speech 5.0 and the four Moonshines.
- `ears/teller.blood`: new. The layers that write what comes next, for Moonshine and for the language models in those that follow.
- `ears/qwen.blood`, `ears/salm.blood`, `ears/asker.blood`, `ears/voxtral.blood`: new. Qwen3-ASR, Canary-Qwen, Granite Speech 4.1 and Voxtral:
  an ear, and a language model that is asked what it heard. Canary-Qwen has Canary's ear, Voxtral Whisper's, Granite Speech 4.1 that of 5.0.
- `ears/gguf.blood`: tables of words are read over all threads, and one that is only looked up stays as the file has it (`Raw`).
- `ears/canary.blood`: the first Cohere Transcribe too, which is a Canary with other marks before the text.
- `ears/text.blood`: `words` leaves out the piece that ends a sentence for TinyASR only (`end`). In the others number 12 is a part of words.
- `ears/any.blood`: `Model.timed`, when each word was said, for Parakeet. Same words, same starts as transcribe.cpp for 95 of 100 words.
- `bench/h4x.blood`, `app/try.cpp`: new, for comparing and for trying the door on a computer.

Android ships two math builds of this same source, not a second model or recognition engine.
`libhexears.so` links the Cortex-A76 / SDOT build; on baseline ARMv8-A (or if CPU features in
`/proc/cpuinfo` cannot be read), the app loads `libhexearsbase.so`, which links the generic ARMv8-A
build without SDOT. Its bridge never loads the fast library. Run `scripts/own/verify/arm64_ears.py`
against the actual NDK-built libraries to check both dependency pairs and the dot-product instructions.
The private release includes both. Freya Miskal's different model architecture is a separate limitation.

For an Android ARM smoke test without a phone, build `bench.h4x.main --target android-arm64 --emit ir`
with `BLOOD_CPU=generic` and SDOT disabled in `ears/cpu.blood`. Link the generated parts with the NDK's
clang (`-static -Wl,--gc-sections -lm -ldl`) and start with `qemu-aarch64-static -cpu cortex-a53`.
Use the same model, PCM, detectors, language, hints and thread count as the fast comparison with
`-cpu max`. Emulator wall-clock timings are not phone latency.
