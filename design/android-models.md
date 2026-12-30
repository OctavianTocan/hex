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

### Medium

- **Freya STT Nano, "Miskal"** (https://x.com/alpsencerozturk/status/2138313263465071057). The published files are 5.9 MB, or 7.7 MB
  with its language model, not 27 MB; 22 million parameters is right. English only, Apache 2.0, weights and engine both public
  (`freyavoice/miskal-en`, `freyavoiceai/miskal`). Its authors report 11.3 % words wrong over seven English test sets, 10.7 % with
  the language model, and 14 to 37 MB of memory. On our clips (24 clear, 10 noisy) it got 15.7 / 33.2 % wrong in 18 MB the fast
  way, 14.1 / 28.2 % in 26 MB with a wider search, and 12.0 / 24.3 % in 28 MB with its language model, at about 0.2 seconds for
  each second of speech. Moonshine Base is more exact on clear speech and ten times the size. The engine is Rust with kernels for phone processors and
  a C interface, and builds on a computer. To solve first: it writes small letters without punctuation and numbers as words, its
  C interface can't stop a decode halfway, and as built a fault in it ends the whole app, so it needs a process of its own or
  another build setting. A second model with the same engine is Turkish.
- **LFM3-Omni 2B, Qwen3-ForcedAligner, OWSM, FireRed and others** through `audio.cpp`, below.

### High

- **TinyASR on the graphics chip** (https://github.com/mahimairaja/tinyasr.blood). It is a port of the TinyASR commit h4x already
  has, `c2e03f2`, with the same weights, the same cutting at silences and nearly the same words. All its gain is the encoder on
  Apple's graphics chip: 3 instead of 3.9 seconds for 608 seconds of English. Nothing of that runs on Android; its own processor
  path is a plain one for checking, without the small-number arithmetic for phone processors that we have. It would mean writing the kernels
  again for Vulkan. Starting the graphics chip takes it 0.2 seconds, so its author advises the original for clips of a few
  seconds, which is what dictation is. The one idea to try: decode only the open sentence again for live words, on the processor.
- **OmniASR** (300M to 7B), **PersonaPlex 7B, Haru 4B, VibeVoice-ASR, Nemotron 3.5 Transcribe 30B**: no engine we have, or 4 to 60 GB.

## Reading aloud

Today h4x uses the phone's own voices. All of these are **medium together**: [audio.cpp](https://github.com/0xShug0/audio.cpp)
has to be built into the app once, with its own way to stop, stream and free memory. The first ones worth having afterwards:

| Voice | Size | Why |
|---|---|---|
| Phonon 40M | 95 MB a language | English and Spanish, small enough to keep |
| PocketTTS Small | from 46 MB | the smallest |
| Kokoro 82M | from 189 MB | many voices |
| NeuTTS Mini | 191 MB | English and Spanish |
| Supertonic 3 | from 193 MB | English and Spanish |
| Piper | 62 MB | one file a voice |

Heavy on a phone but the same engine: Qwen3-TTS 0.6B (2 GB), OmniVoice (1.4 GB), Kitten TTS 2 (2.2 GB), VoxCPM2 (3 GB).

**High:** ZONOS3 Mini, Drama 3 and MiniMax Music 3 (30 to 57 GB), and sanoTTS, which has files but no engine we know works.

## Meetings and sound

- **Low, in the app:** Nemotron 3 Diarization, 109 MB, for who speaks when.
- **Medium, through audio.cpp:** ReDimNet2 and WeSpeaker (know a voice again, 26 to 50 MB), Smart Turn (when somebody has finished, 32 MB),
  FireRed VAD, and taking noise away with MossFormer2 or DeFormer (about 100 MB).
- **High:** Dialog-DCN and Qwen-Audio (4 to 70 GB).
