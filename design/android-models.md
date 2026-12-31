# Models for h4x on Android, and what each would take

Written on 30 December 2026. h4x is only for its two users, so a licence rules nothing out. Effort is an estimate:

- **Low:** our engine already opens the file. One line in `scripts/own/models.mjs`.
- **Medium:** another engine has to be built into the app once. After it, each of its models is low.
- **High:** nobody has an engine for phones, or the model needs more memory than a phone gives an app.

Speech was measured on a shared, busy computer, not on a phone: words wrong in FLEURS, clear and with noise. Speed there says
little about a phone. The first group read 24 clear and 10 noisy clips a language, the second only 8 and 8, so a few points
between two models of the second group mean nothing.

## Dictation

### Low, in the app

| Model | Size | English | Spanish | Romanian |
|---|---|---|---|---|
| GigaAM Multilingual v2 | 465 MB | 6.1 / 4.5 % | 3.5 / 7.8 % | 4.4 / 15.3 % |
| Cohere Transcribe 2 Nano, small | 335 MB | 6.5 / 3.5 % | 4.1 / 6.1 % | no |
| Canary 180M Flash | 218 MB | 8.1 / 8.4 % | 4.7 / 33.5 % | no |
| Canary 1B v2 | 735 MB | 6.1 / 10.4 % | 4.0 / 11.3 % | not measured |
| Nemotron Labs Unified | 485 MB | 5.7 / 11.9 % | 4.4 / 20.9 % | 12.3 / 30.6 % |
| Parakeet v3, small | 485 MB | 6.5 / 6.9 % | 8.9 / 13.0 % | not measured |
| Moonshine Medium | 296 MB | 7.9 / 27.7 % | no | no |
| Moonshine Base | 77 MB | 9.6 / 37.1 % | no | no |

Second group:

| Model | Size | English | Spanish | Most memory |
|---|---|---|---|---|
| Moonshine Tiny | 35 MB | 15.1 / 42.1 % | no | 124 MB |
| Moonshine Small | 199 MB | 7.6 / 27.4 % | no | 527 MB |
| SenseVoice Small | 253 MB | 12.2 / 14.6 % | no | 367 MB |
| Granite Speech 5.0, English | 506 MB | 15.1 / 7.9 % | no | 597 MB |
| Nemotron Streaming English | 475 MB | 8.1 / 35.4 % | no | 921 MB |
| Qwen3-ASR 0.6B, small | 590 MB | 7.6 / 7.9 % | 3.3 / 18.5 % | 1,149 MB |
| Parakeet 1.1B English | 825 MB | 8.1 / 11.6 % | no | 1,560 MB |
| Canary 1B Flash | 677 MB | 5.8 / 5.5 % | 5.2 / 42.7 % | 1,414 MB |

The largest ones read only 5 and 5 clips a language, Voxtral 3 and 3. Voxtral needs a phone with a lot of memory and took about
three seconds for each second of speech even on the computer, so expect to wait for it.

| Model | Size | English | Spanish | Most memory |
|---|---|---|---|---|
| Whisper large-v3-turbo, small | 536 MB | 10.8 / 7.4 % | 1.5 / 11.6 % | 657 MB |
| Whisper large-v3 | 997 MB | 8.3 / 8.4 % | 1.5 / 11.6 % | 1,357 MB |
| Granite Speech 4.1 2B | 1.6 GB | 6.7 / 25.3 % | 6.9 / 15.2 % | 1,676 MB |
| Canary-Qwen 2.5B | 1.7 GB | 8.3 / 5.3 % | no | 2,658 MB |
| Voxtral Mini 3B | 3.0 GB | 3.0 / 3.1 % | 1.4 / 6.8 % | 3,148 MB |

### Medium, in the app

- **Freya STT Nano, "Miskal"** (https://x.com/alpsencerozturk/status/2138313263465071057). The published files are 5.9 MB, or 7.7 MB
  with its language model, not 27 MB; 22 million parameters is right. English only, Apache 2.0, weights and engine both public
  (`freyavoice/miskal-en`, `freyavoiceai/miskal`). Its authors report 11.3 % words wrong over seven English test sets, 10.7 % with
  the language model, and 14 to 37 MB of memory. On our clips (24 clear, 10 noisy) it got 15.7 / 33.2 % wrong in 18 MB the fast
  way, 14.1 / 28.2 % in 26 MB with a wider search, and 12.0 / 24.3 % in 28 MB with its language model, which is how h4x runs it.
  Moonshine Base is more exact on clear speech and ten times the size. It writes no punctuation; h4x adds capitals, the last full
  stop and digits. `miskal-in-app.patch` lets a dictation be stopped halfway (45 ms at most on a computer) and keeps a fault from
  ending the app. The build for phone processors wrote the same words as the one for computers. After two seconds of silence it
  writes "okay", so it relies on h4x not sending silence. A second model with the same engine is Turkish.

### Medium, left out

- **LFM3-Audio 2B** for dictation: 8.7 / 11.6 % in English, 1.9 / 14.0 % in Spanish, no Romanian, 1.5 GB of memory. Cohere Nano, small, does
  as well in 335 MB and runs on Blood STT, which this doesn't. As a voice it is in the app, below.
- **Qwen3-ForcedAligner** (1.1 GB): says when each word of a given text was said. Nothing in h4x would use it: where that is needed,
  Parakeet gives it with its text.

### Tried and left out

Five clear and five noisy clips a language, on a computer with four threads.

| Model | Size | English | Spanish | Romanian | |
|---|---|---|---|---|---|
| Voxtral 4B Realtime | 3.1 GB | 30.8 / 60.0 % | 3.8 / 19.6 % | | 2 s for a second of speech, 3.5 GB of memory |
| OWSM base | 118 MB | 16.3 / 32.3 % | 9.0 / 33.7 % | 54.7 / 111 % | |
| OWSM small | 432 MB | 9.9 / 12.8 % | 6.2 / 18.5 % | 30.5 / 104 % | 1.7 GB of memory |
| OWSM medium | 720 MB | 11.6 / 13.4 % | 4.3 / 21.9 % | 24.7 / 52.7 % | 2.5 GB of memory |

**FireRedAudio** is 14 GB.

### High

- **TinyASR on the graphics chip** (https://github.com/mahimairaja/tinyasr.blood). It is a port of the TinyASR commit h4x already
  has, `c2e03f2`, with the same weights, the same cutting at silences and nearly the same words. All its gain is the encoder on
  Apple's graphics chip: 3 instead of 3.9 seconds for 608 seconds of English. Nothing of that runs on Android; its own processor
  path is a plain one for checking, without the small-number arithmetic for phone processors that we have. It would mean writing the kernels
  again for Vulkan. Starting the graphics chip takes it 0.2 seconds, so its author advises the original for clips of a few
  seconds, which is what dictation is. The one idea to try: decode only the open sentence again for live words, on the processor.
- **OmniASR** (300M to 7B), **PersonaPlex 7B, Haru 4B, VibeVoice-ASR, Nemotron 3.5 Transcribe 30B**: no engine we have, or 4 to 60 GB.

## Reading aloud

In the app, through [audio.cpp](https://github.com/0xShug0/audio.cpp) in a library of its own (`cpp/voice.h`, `own/speech/Voices.kt`),
beside the phone's own voices. Measured on a computer with four threads, after the voice was opened:

| Voice | Size | Languages | First sound | For a second of speech | Most memory |
|---|---|---|---|---|---|
| Phonon 40M | 95 MB a language | en es de fr it pt | 0.3 s | 0.43 s | 259 MB |
| PocketTTS | 128 MB a language | en es de fr it pt | 0.1 s | 0.43 s | 306 MB |
| PocketTTS Small | 47 to 112 MB | en | 0.2 s | 0.34 s (7M) | 111 MB (7M) |
| Supertonic 3 | 193 MB | en es ro de fr it pt | a sentence at a time | 0.34 s | 220 MB |
| NeuTTS Mini | 191 MB | en es de fr it pt | 1.0 s | 0.49 s | 297 MB |
| LFM3-Audio 2B | 1.4 GB in two files | 18, not ro | 0.6 s | 0.72 s | 1,344 MB |
| Kokoro 82M | 190 MB | en es fr it pt | 80 letters at a time | 0.73 s | 705 MB |
| ZONOS3 Mini | 1.2 GB in three files | en es ro de fr it pt | 0.9 s | about 0.5 s | 1,520 MB |
| Kitten 2 Mini | 389 MB | en es de fr it pt fi nl sv | 80 letters at a time | about 0.7 s | 802 MB |
| Pokka Mini | 175 MB | en | a sentence at a time | 0.12 s | 325 MB |
| sanoTTS | 6 to 9 MB a language | en es ro de fr it pt | a sentence at a time | 0.07 s | 132 MB |
| Chotu | 4 MB | en | under 0.1 s | 0.02 s | 30 MB |
| tiny-voca | 24 MB | en | a sentence at a time | 0.02 s | 48 MB |

"About": the computer had other work then, so these compare the processor's time on one thread with Kokoro's.

All of them stop within 70 ms, LFM3 within 170. A dictation model wrote down every sentence they were tested with, in English, Spanish and Romanian,
without a mistake. Kokoro makes a whole sentence before any of it sounds, and 14 seconds in one go take 1.7 GB, so it gets 80 letters at a
time, and Kitten too. Kokoro, Kitten, Chotu and sanoTTS need eSpeak-ng, whose library is built for Android (`cpp/audio-espeak.patch`)
and whose data is made on a computer (`scripts/own/espeak.sh`). ZONOS3 as its makers set it goes on with nonsense after a very short text
(nine seconds after "Da."), so it gets less chance and an end (`cpp/voice.h`). **Piper** left out: its converted file holds one English voice.

The same check for the six new ones: ZONOS3 and Kitten without a mistake in English, Spanish and German, Kitten also in French, Italian, Dutch, Swedish and Finnish
(not in Danish or Turkish, so those are left out), ZONOS3 with two harmless ones in 28
Romanian words from a Spanish voice (an American one got 14 wrong, so each language offers only voices that can speak it). Pokka, Chotu and tiny-voca without one in English. sanoTTS is right in English and German, and drops or slurs a sound now and
then in the others: 6 of 38 Romanian words and 6 of 31 French ones were written down differently.

### The fastest growing ones, 31 October to 30 December 2026

By the likes that voices on Hugging Face gained in those two months (its daily lists in `cfahlgren1/hub-stats`), with one place for all sizes of a model:

| | Likes gained | Here |
|---|---|---|
| NeuTTS Mini | 847 | in the app |
| Phonon | about 700 | in the app |
| Caramel 2 | 661 | no engine but Apple's, 2.4 GB |
| Chotu | 576 | in the app |
| ZONOS3 Mini | 554 | in the app |
| IndicF5, Indic Parler-TTS | 447, 438 | Indian languages, and only with a Hugging Face account |
| Audio8 Realistic Air | 440 | has no voice of its own, 1.4 GB |
| Libra-TTS | 432 | tried: right, but takes several times as long as it speaks |
| Drama 3 | 383 | 16 GB at the least |
| Irodori v5 | 361 | Japanese only, 1.9 GB |
| Kokoro | 348 | in the app |
| tiny-voca | 326 | in the app |
| MaskGCT | 309 | no engine, 6.6 GB |
| sanoTTS | 271 | in the app, Pokka too (253) |
| OmniVoice, Reverb | 234, 167 | Reverb tried: right, but takes several times as long as it speaks. OmniVoice is the larger one it was made from |
| Underdog Woof | 221 | no engine we know works |
| Kitten 2 Mini | 77 | in the app |

Heavy on a phone but the same engine: Qwen3-TTS 0.6B (2 GB), Kitten TTS 2 (2.2 GB), VoxCPM2 (3 GB). Chatterbox Turbo (0.7 GB, English) didn't
finish four words in 100 seconds on one thread.

## Meetings and sound

- **Low, in the app:** Nemotron 3 Diarization, 109 MB, for who speaks when.
- **In the app:** WeSpeaker ResNet34-LM, 27 MB, knows a voice again in another meeting, if somebody asked for that. On 38 recordings of 26
  people, half of them made to sound like a room, with 3 to 6 s of each clip: 13 of 14 known again on another day, 1 of 689 taken for somebody else,
  about 75 ms for a second of sound and 113 MB. ReDimNet2 did as well in a first test but is four times slower and takes 303 MB.
- **Tried and left out:** Smart Turn (32 MB), which should hear when somebody has finished. It finds every real end, but it also says
  "finished" at 27 of 42 pauses in the middle of a sentence, so it would cut people off. DeFormer takes music apart into instruments, not noise
  away from speech, and needs over a minute for a few seconds.
- **In the app:** FireRedVAD, 2.3 MB, tells a voice from music before a Whisper writes (`android-blood-stt.md`).
- **Tried and left out:** taking noise away before dictation. With MossFormer2 Whisper Small got 33.2 instead of 21.8 words of 100 wrong in noise
  and Cohere Nano 14.4 instead of 3.5, with GigaEdge Whisper Small 54.0. The models know noise better than what is left of a cleaned voice.
- **High:** Dialog-DCN and Qwen-Audio (4 to 70 GB).
