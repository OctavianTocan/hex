# One speech engine for h4x: Blood STT

Plan, 30 December 2026. Asked for by Tavi: Blood STT becomes the only engine that turns speech into text, with no switch and no
fallback. What was read, what was run and what is only intended is said each time.

## December 31 follow-up: what actually ran

The historical table below is a same-file comparison on a computer. Separately, [the Android 13 phone run](../android/ime-lab/memory/2026-12-31.md) reports repeated real speech-service requests, decoder switches, and memory use with synthetic audio. Build 29978921 keeps verified model weights across native errors and reports which fallback was used. The Android package now builds baseline ARM64 and accelerated math from the same Blood source; [the CPU replay](../android/ime-lab/memory/2026-12-31-arm64.md) distinguishes instruction compatibility from recognition quality. Freya Miskal still needs its own native decoder. No full proof of all accents, noise, hardware or settings is claimed.

## Original port notes, 31 December

Blood STT is the default, on by itself for everybody who never touched its switch, and reads every model of the list but Freya Miskal, and the
Whisper Tiny inside the app. whisper.cpp and transcribe.cpp are still there and step in when it fails or
is switched off. TinyASR's own engine, in Rust, is gone: its packs have no other. **Still never run on a phone by the one who built it.**

**The models of h4x's list, the same files on both engines**, on a computer: words wrong of 100, the older engine then Blood STT, 16
recordings of FLEURS a language (8 clear and 8 noisy; Norwegian, Swedish and Korean 8 clear). A point is one or two words here.

| Model | |
| --- | --- |
| Kirinki 110M | English 10.4, 8.0 |
| Cohere Transcribe 2 Nano, small | English 5.7, 5.7; Spanish 4.6, 4.6 |
| KoASR Nano 450M | English 5.7, 5.7; Korean, by letters 9.7, 9.7 |
| NB-Whisper Medium, KB-Whisper Medium | Norwegian 7.6, 7.6; Swedish 10.9, 10.4 |
| Whisper large-v3-turbo, small | English 9.5, 8.9; Spanish 6.2, 8.2; Korean, by letters 11.2, 9.1 |
| Parakeet v3, small | English 8.0, 7.4; Spanish 7.2, 8.5 |
| Parakeet v2 | English 7.4, 8.3 |
| Parakeet Unified English | English 5.4, 5.1 |
| Canary 1B Flash, Canary 1B v2 | English 5.7, 5.1 and 6.8, 6.5; Spanish 22.4, 22.1 and 6.2, 8.5 |
| Canary 180M Flash | English 6.8, 7.7; Spanish 20.3, 15.2 |
| Orukeet | English 5.1, 4.8; Spanish 5.9, 5.9 |
| Fluid Speech Pro | English 6.0, 5.4; Spanish 5.4, 5.1 |
| Parakeet Ultra | English 7.4, 7.1; Spanish 3.9, 3.9 |
| Underdog Bark 3.0 Pro, Clean | English 6.8, 5.4 and 7.7, 8.9 |
| Parakeet 1.1B English | English 9.8, 8.0 |
| Nemotron Labs Unified | English 6.2, 5.7; Spanish 11.1, 9.0 |
| Nemotron 3.5 | English 20.2, 20.5; Spanish 10.3, 9.8; Korean, by letters 15.6, 15.6 |
| Nemotron Streaming English | English 21.4, 19.6 |
| Cohere Transcribe 2 | English 4.8, 4.8; Spanish 2.6, 2.8 |
| ivrit.ai Whisper large-v3-turbo | Hebrew 22.3, 24.1 |
| Whisper large-v3 | English 6.8, 5.7; Spanish 6.7, 7.5 |
| Whisper large-v3-turbo | English 8.3, 7.7; Spanish 6.4, 6.9 |
| GigaAM Multilingual v2 | English 6.0, 6.0; Spanish 4.9, 5.1; Romanian 11.5, 11.5 |
| GigaAM v3 | Russian 7.9, 7.6 |
| Cohere Transcribe, the first | English 6.5, 6.5; Spanish 4.6, 4.9 |
| SenseVoice Small | English 13.4, 13.7; Chinese 5.0, 4.5; Japanese 7.5, 6.3; Korean 14.3, 14.5 (all but English by letters) |
| Granite Speech 5.0 | English 8.3, 8.6; French 6.6, 7.0; German 0.5, 0.9 |
| Granite Speech 5.0, English | English 11.6, 11.6 |
| Qwen3-ASR 0.6B | English 8.3, 8.0; Spanish 8.7, 8.5; Romanian 44.5, 42.6; French 6.6, 8.1; Russian 9.3, 7.9; Chinese 2.5, 2.5; Japanese 9.6, 9.8; Korean 11.8, 10.8 (the last three by letters) |
| Granite Speech 4.1 | English 25.3, 5.4 |
| Canary-Qwen | English 7.1, 6.2 |
| Voxtral | English 5.1, 4.8 |
| Moonshine Small, Medium | English 17.3, 17.3 and 17.0, 17.0, the same words |
| Moonshine Base, Tiny | English 9.6, 10.0 and 12.0, 12.2 on 24 clear recordings; 37.1, 40.1 and 54.0, 52.5 on 10 noisy ones |

**TinyASR**, 12 packs, the engine in Rust and then Blood STT, clear recordings: English 10.8, 10.0 (noisy 23.8, 19.8); Spanish 9.2, 8.1 (noisy
17.4, 17.4); French 5.9, 5.9; German 6.3, 6.3; Swedish 14.0, 16.1; Norwegian 7.6, 6.9; Russian 7.9, 5.8; Chinese, by letters 4.2, 3.6; Hebrew
27.7, 27.7; Polish 4.1, 4.1; Hungarian 14.4, 13.4; Turkish 8.3, 9.8; Indonesian 2.7, 2.7; Arabic 16.6, 16.0; Greek 5.6, 5.0. Most are faster. Own
words are found as its authors do it (`graph.blood`, after their `context.rs`), and the language among several with their listener.

**Whisper Tiny**, whisper.cpp then Blood STT, clear and noisy: English 24.6, 14.9 and 159.9, 56.9; Spanish 26.1, 26.7 and 123.5, 70.4; Romanian
92.3, 82.8 and 222.5, 104.1. More than 100 means words made up behind a noise. Two to three times faster, 84 MB against 100. It is read from
where it lies in the app, without a copy.

Moonshine Base and Tiny lose a little by rounding what goes into a layer to 8 bits: without that they did as well as on the older engine,
or better, but would take four times the memory.

The Whispers above Small were first run with only a second of silence after the voice, as Blood STT does, which made large-v3-turbo make up
sentences behind a noisy voice (Spanish 17.5). They get all of their 30 s now, as on the older engine, and take as long as there; the numbers
of the other large ones are from before that.

**The four with a language model inside** (Qwen3-ASR and QwenCleo, Granite Speech 4.1, Canary-Qwen, Voxtral) came last. Only the smallest
Qwen3-ASR was run; the 1.7B ones and QwenCleo have the same design and other sizes. What to know about them:

- Granite 4.1 said nothing for some noisy recordings, on both engines: the first thing it wanted to write was the end. It has to say one
  piece now before it may end. Where nobody speaks the voice detector stops it before that. One Spanish recording comes out in English, on both.
- All four wrote words for music ("Thank you."), so the second voice detector is asked for them too, as for Whisper.
- Time for the same recordings on a computer whose processor multiplies bytes no faster than floats, older engine then Blood STT, seconds:
  Granite 4.1 85, 107; Canary-Qwen 81, 89; Qwen3-ASR 0.6B 25, 27, all before the change to 4 bits below. Voxtral takes about a third
  longer (12 to 13 s a recording, 15 to 18). Phones have an instruction for it (SDOT); nobody timed one.
- Memory Android can't take back, MB, older engine then Blood STT: Qwen3-ASR 0.6B 471, 923; Granite 4.1 122, 1,995; Canary-Qwen 758, 2,221; Voxtral 600,
  3,800, also before it (Canary-Qwen now 1,980).

**Models of 4 bits** keep two numbers for each 32 weights, a scale and a shift. The shift was worked out in a pass of its own, by one thread, and
both were kept as whole floats. Now it is done with the rest and both are halves: a step of Canary-Qwen takes 44 ms instead of 54 and its
memory falls by an eighth; Granite 4.1 and Voxtral take 2 to 7 of 100 less time. The halves round, so 8 of 126 recordings came out with
another word or comma with Granite 4.1, Canary-Qwen, Voxtral, Whisper Small and turbo, most of them cuts of half a second or less. With
Parakeet, Cohere, Nemotron, Canary 180M, SenseVoice and Qwen3-ASR none of 266 did.

**A piece of words that went missing.** TinyASR ends a sentence with piece 12, and Blood STT left piece 12 out for every model: "at" inside words
with English 110M and Parakeet 1.1B ("pient" for "patient"), "er" with v2, "ou" with Unified and Nemotron Streaming, "n" at the start of some
with Nemotron Labs Unified, the letter "т" with GigaAM v3. In Parakeet v3 and those made from it the number is no part of a word. Only TinyASR
leaves it out now. The rows of these models above are from before that; English 110M went from 10.7 to 10.3, Nemotron Labs Unified in
Romanian from 18.4 to 17.7 (34 recordings each).

**Music.** For 5 of 7 pieces of music without a voice both Whispers wrote words nobody said ("Oh", "so", "Thank you."), because Silero, the
voice detector, lets music through. FireRedVAD (2.3 MB, in the app) is asked as well before a Whisper writes, about 20 ms: one of the
seven still passes. All 117 recordings of speech pass, and of cuts of 0.3 s 71 of 72 clear and 27 of 30 noisy ones. The other models
wrote nothing for music and don't ask.

**What had to change before it could be the default:** quiet speech was taken for silence (4 of 12 recordings at -30 dB, now none), Parakeet
v3 lost words said alone, and Whisper Small said such a word several times ("Vale Vale Vale": 33 words of 100 wrong in Spanish, now 14; the
older engine 12).

**Memory that Android can't take back, at most, MB, older engine then Blood STT:** Whisper Small 350, 336; English 110M 180, 208; Cohere Nano
257, 515; Parakeet v3 515, 714, for 7 s of speech. The older engine leaves the model in its file, Blood STT copies it.

**A long recording** is heard four pieces at a time, which takes more. With less than 500 MB free h4x tells it to spare memory, and then it
hears one piece after another: as many mistakes, up to half as long again. At most, MB, as usual and sparing:

| Model | Recording | As usual | Sparing |
| --- | --- | --: | --: |
| Whisper Small | 7 min | 714 | 446 |
| Parakeet v3, small | 7 min | 1,099 | 847 |
| Qwen3-ASR 0.6B | 7 min | 1,433 | 1,025 |
| Cohere Nano, small | 2 min | 769 | 592 |
| Granite Speech 4.1 | 41 s | 1,778 | 1,791 |
| Canary-Qwen | 41 s | 2,043 | 1,949 |
| Voxtral | 41 s | 3,728 | 3,321 |

So every downloaded model fits into 1.1 times its file and 250 MB, which h4x asks for before it opens one. Until 31 December the older engine
stepped in when a model needed more than that; now memory is no reason for it any more.

## Where it stood, 30 December, evening

- **Android library:** built, both kinds, 1.3 MB with all five engines. It imports none of the calls `check-imports.cmake` forbids. Never run on a phone.
- **ARM:** both kinds wrote the same sentence as on a PC, letter for letter, with TinyASR in QEMU. Speed there means nothing.
- **Cancel:** on a PC, through the same door, a decode is gone 71 to 152 ms after it is cancelled, with TinyASR, English 110M, Whisper Small and Cohere Nano. The next decode was right each time.
- **Same files, same recordings** (FLEURS, 24 clear and 10 noisy clips a language; words wrong of 100, today then Blood STT):

| | English | English, noise | Spanish | Spanish, noise | Romanian | Romanian, noise | Memory, MB |
| --- | --- | --- | --- | --- | --- | --- | --- |
| TinyASR | 10.8, 10.0 | 23.8, 19.8 | 9.2, 7.8 | 17.4, 20.0 | | | 145, 165 |
| English 110M | 9.4, 9.2 | 16.3, 14.4 | | | | | 506, 315 |
| Cohere Nano | 6.5, 6.5 | 5.0, 3.5 | 4.1, 4.1 | 6.1, 6.1 | | | 855, 1002 |
| Whisper Small | 8.1, 7.3 | 25.2, 21.8 | 7.0, 7.4 | 60.9, 28.3 | 37.3, 36.8 | 55.0, 59.0 | 380, 649 |
| Parakeet v3 | 6.1, 5.9 | 5.4, 9.4 | 8.4, 4.1 | 13.0, 10.0 | 12.8, 12.1 | 34.7, 32.4 | 1482, 1405 |

Parakeet's Spanish with noise is without the second hearing (24.8 with it); the other rows were taken before that change. Ten clips are few: one
clip makes up most of its difference in English. Times were taken on a busy computer and are not given. Long recordings were cut for
today's engines at fixed places, not where h4x cuts them, so they are not compared here.

Own words, translation, a few languages and times of words came later that day. Still missing: reasons for a failure, less memory for Whisper.

Source: https://github.com/forktheseguys/blood-stt at `5c70afacc55d8e1ecfcc932de71646c5c40f0d4b`, Apache-2.0, made for Blood 0.0.23.
Each copy has to carry its `LICENSE`, `NOTICE` and `THIRD-PARTY.md`, and say that the files were changed.

## What was found by reading

**Android.** The Blood compiler installed here, 0.0.25, lists `android-arm64` and turned Blood STT into intermediate code for it.
Nothing was linked or run. Its guide rules out static libraries for Android, so this has to be a shared one, made by
`--emit cdylib` or by the Android tools from that intermediate code, as `tools/mac.sh` does for a Mac.

**Processors.** Blood STT chooses its arithmetic when it is built. ARM has a fast path (`SDOT`), used for Macs until now. A phone
without those instructions would crash on it, so h4x needs two builds of the library and has to choose before loading one.

**Models.** Read from the headers of the files h4x pins, compared with what the loaders accept.

| h4x's model | Design in the file | Blood STT | Instead |
| --- | --- | --- | --- |
| TinyASR, 12 files | TinyASR | reads the format; in the app since 31 December | |
| Whisper Small, the default, and Tiny in the app | whisper.cpp | reads the format | |
| Whisper large-v3-turbo, ivrit.ai, NB and KB Medium | Whisper | reads the format | |
| Parakeet v2, v3, Ultra, Orukeet, Fluid Speech Pro, Underdog Bark ×2, English 110M | Parakeet TDT | reads the format | |
| Parakeet Unified English | Parakeet RNN-T | whole recordings only | |
| Cohere Transcribe 2, 2 Nano, KoASR Nano | `cohere_v2` | reads the format | |
| Kirinki 110M | not looked at: it is on our own server | same size as English 110M, probably | |
| **Qwen3-ASR 0.6B and 1.7B** | `qwen3_asr` | **refused** | Whisper large-v3-turbo |
| **QwenCleo 1.7B** (Egyptian Arabic) | `qwen3_asr` | **refused** | Cohere Transcribe 2, not trained for the dialect |
| **Cohere Transcribe** (the first) | `cohere_asr` | **refused** | Cohere Transcribe 2 |
| **Nemotron 3.5** | Parakeet that hears bit by bit | **refused** | Parakeet v3, or Whisper large-v3-turbo for ar, hi, ja, ko, zh, vi, tr |
| **GigaAM v3** (Russian) | `gigaam` | **refused** | Parakeet v3 |
| **Granite Speech 5.0** | `granite_speech5_ctc` | **refused** | Cohere Transcribe 2 Nano |

"Reads the format" means that the loader accepts the design. No h4x file was opened with it. Canary comes as a new model.
Somebody who chose a refused model is told so and offered the other one. h4x never changes it silently, and never deletes the file.

**What h4x has and Blood STT has not:**

| h4x needs | Blood STT today | Work |
| --- | --- | --- |
| Stop a decode at once | no way to stop | a mark for each job, asked between layers and between pieces |
| Own words as hints for Whisper, Parakeet and TinyASR | none | a prompt for Whisper, a bias in the searches of the others |
| Translation into English | none | Whisper's translate piece in `Whisper.task` |
| Choose among a few languages | one language or all | keep only the allowed ones, and give back how likely each was |
| When each word was said (sentence ends) | known inside for Parakeet, not given out | give it out |
| Model from the app or a file already open | a path | take a file descriptor; the bundled Tiny has none |
| Say why it failed | a text in English | fixed codes: cancelled, memory, file, design, failed |
| Sound and text never in a log | not looked at in full | check every place that writes |

**Memory.** Its own numbers, on a Linux server, for the same file: Whisper Small 561 MB where transcribe.cpp takes 332, large-v3-turbo
1,432 against 673, Cohere Nano 754 against 670. Parakeet v3 is about level, Ultra and Canary take less. It opens files up to 16 times slower.
Whisper Small is h4x's default and lives in the keyboard's process, which Android ends when memory is short. This is the largest risk of
the change, and only a phone can answer it. h4x's own rule for whether a model fits (file plus 250 MB) would be too low.

**Speed.** Its page shows 1.0 to 3.5 times less time than transcribe.cpp for most models with the same file. All of that is a server or a Mac. There is no
Android number at all.

## The design

One library, `libhexears.so`, and one Kotlin door, `Ears`, in place of `Whisper`, `Parakeet`, `OwnSpeech` and `TinyAsr`:

```
open(file, voice detector, threads) -> session, or why not
decode(session, job, sound, languages, words, translate) -> text, words with times, language, or why not
cancel(job)            from any thread, for exactly this job
close(session)
```

- `CaptureDecoder` stays as it is: it already prepares text at pauses, joins only final pieces and never types a preview.
- One lock, one loaded model, freed after two minutes or when Android asks, as now.
- A cancel belongs to its job and goes away with it. The engine says why it ended, and Kotlin never guesses.
- A model file is deleted only when its SHA-256 is wrong. Too little memory or a failed decode keeps it.
- whisper.cpp, transcribe.cpp and the Rust TinyASR go in the same change. llama.cpp stays: it writes text and hears nothing.

## What was proved, and what was not

`scripts/own/verify/speech_lifecycle.py` tries every order of events for two keyboard takes and one of Android's speech service:

| | Situations | Rules broken |
| --- | --: | --: |
| h4x today | 448,025 | 2 |
| The design above | 437,741 | 0 |

The rules: a take ends once, with its text, a reason or a cancel; the text covers the whole recording; keyboard takes arrive in order; a
cancelled decode stops; a cancel is never read as a broken model; no mark is left behind.

**Both failures of today are in the code as read.** One slot holds the last cancelled job (`SpeechModel.abandoned`, and one in each
library). If the speech service and the keyboard are cancelled right after one another, the second takes the first one's place. Then
the first decode runs on, or, if it had just stopped, `decodeStandard` takes the empty result for a broken file and deletes the downloaded
Whisper Small. It needs both in use at the same moment, so it should be rare. It was not made to happen on a phone.

Not covered: the Kotlin and native code itself, the lock (taken as given), memory, changing the model or language on the way, takes longer
than two steps, meetings, downloads, threads inside the engine. No proof can say that the words are right: only recordings can.

## Steps, and what decides each

1. **Build it here** and compare with today's engines: same h4x files, same recordings, in English, Spanish and Romanian, mixed, noisy and
   long. Words wrong, time, start cold and warm, memory at most. If a model gets clearly worse, stop and say so.
2. **Extend it** with the table above, cancel first.
3. **Build it for Android**, both libraries, with the check of imports that the others pass.
4. **Replace** the four doors with `Ears`, tell people about refused models, then take the old engines out.
5. **Measure on a phone or emulator**, once allowed: memory of Whisper Small in the keyboard above all.
6. **Extend the model** with loading, memory, changes of model and language and meetings, and compare it with the finished code line by line.

Step 1 waits for a permission: Claude Code's safety check refuses to build and run code that was downloaded.
