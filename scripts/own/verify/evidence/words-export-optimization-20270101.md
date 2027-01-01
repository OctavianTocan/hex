# Measured words export and local replacement preference codecs

## Exact candidate

- Source `1d984f7e12caf8052244076356cfcf74a1854879`, ordinary build29979848, actual package `com.octaviantocan.hex`, minSDK29, all48 required native functions/callbacks present. Ordinary unsigned APK333969420 bytes, SHA256 `b52a4bcb4a0f7cbd80e60b8eee354f04f82ec9d4b784df1596721f8d1b704ea0`. Candidate passed normal mandatory Android gate and includes four measured cycles below.

## Production checks

Targeted actual pure words export and local preference codec components on mini-001 AMD Ryzen 7 7735HS, Kotlin 2.4.21 / JRE21.0.12, processor cap2/lowered priority, ThreadMXBean current-thread allocation, eight warmups/nine alternating timed rounds unless otherwise indicated. No Android preferences, user vocabulary, real text, actual microphone/device/model or network content. Synthetic inputs and exact host component measurements; no application-wide or quality claim. Export replay uses the actual own APP_TITLE "h4x" from build.gradle.kts via a host BuildConfig constant, not an Android-generated APK claim.

### Cycle 48: direct JSON quote output buffer

- Actual intermediate WordsWriter.kt `52db29bf3068ab4ff470c6ca117ebbc88e741ad23924d64e21308ea677e78c79`, previous renamed source `f92992defb32601a39e325b1fa23d6107bcd94472111699e3335d8ae063aeb39`, replay `bc8819cc5bbca7b40b624af844a916e9dc88f03e2e28d766204c981441bd9c36`, exact host own BuildConfig fixture `ae712a358ddb9c7e8680a547b438335613d84cdd79d0c1cf81a1bf7567f9e4af`. Actual WordsText 3008ad453291c0c02d4004fd2bf5f7db4be6d240261b3e88f7fe2b1727ae86b4, WordsReader 08a4fec2b74f601f7241a44571bd76b4fb553bd468271df656231662ee035a7a, StrictJson 5403159404a964ffd96bedece49ac21d86ba319f6800bb1d8fbfb3b1a1bdf622, WordReplacements 2d83442ae4aea86a9f368bca073d4727f7d53f39361be74ad160320840249e96. Same quote/escape/field order/counts/omitted entries, append directly into final JSON builder. 67,742 byte-identical actual exports (20,397,322 bytes,18,599 omitted entries), exact count/reason lists and strict WordsReader results incl all UTF16 units, malformed/escaped strings, duplicates, limits and learned include/in-use. Two abstract quote-buffer prefix/closing obligations UNSAT +1 missing quote SAT (`words_export_quote.smt2`).

| Export | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 10 literal | 9,727 | 8,925 | 11,961 / 8,281 |
| 10 escaped | 24,484 | 6,180 | 13,000 / 8,505 |
| 100 literal | 51,919 | 46,808 | 108,073 / 72,273 |
| 100 escaped | 64,724 | 55,303 | 136,201 / 93,121 |
| 1000 literal | 326,419 | 292,159 | 684,259 / 452,299 |
| 1000 escaped | 395,887 | 354,230 | 780,339 / 476,299 |

1,000/200/36 calls/round. 100–1000 records ~1.11–1.17× and 31–39% lower allocation; 10 small startup/JIT variation (no broad 4× speed claim). Reproduce isolated cycle48 `512eb22b`, `scripts/own/verify/words-export-quote.sh a5bfd83e <fresh-SSD-output>`.

### Cycle 49: one-pass ordered export entry validation

- Actual intermediate/final WordsWriter.kt `dc21c8cd109535aa9d62af0b381b3b68a9955c902eed4a9d6497084ec02becc8`, previous renamed source `dc4d86d2eba06d9058d8b80c0430b14c070e3e7d022249964479ffe452a9a7ff`, final warm-replay `cba5f3228b1863c019ad15b80ed25153dbb81d8853cdeab92bd71e157fcd903e`, same actual dependencies and own BuildConfig. Eliminate normalized key duplication and source queue; custom entries then enabled learned entries in same order, original cap/intrinsic/duplicate reason priority, same learned marker. 67,742 byte-identical exports/reader/count/skip outcomes as48. Two scoped reason and key-set membership obligations UNSAT +1 duplicate-priority negative SAT (`words_export_order.smt2`). Initial noisy high-I/O replay showed 100-literal regression; not accepted. Repeated same exact source on quiet host with twenty warmups, all retained workload medians improved.

| Export | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 10 literal | 22,944 | 16,960 | 8,278 / 7,704 |
| 10 escaped | 5,305 | 4,593 | 8,489 / 7,809 |
| 100 literal | 44,470 | 38,697 | 72,240 / 66,432 |
| 100 escaped | 52,838 | 47,076 | 93,088 / 87,280 |
| 1000 literal | 273,005 | 242,658 | 452,264 / 411,904 |
| 1000 escaped | 337,821 | 309,244 | 476,264 / 435,904 |

1,000/200/36 calls/round;1.09–1.35× and ~6–9% lower allocation. Reproduce isolated candidate `919e076c` vs `512eb22b` using final `scripts/own/verify/words-export-order.sh`.

### Cycle 50: shared direct escaped-field writer for preference formats

- Actual intermediate pure DictationFixes extraction `c255abd7ade048f1d859bcdc669e4276971848e3480e032ce8c455af3f89a267`, prior renamed `4cb0c6a871566a332f906e5d8893cb9187318cdf5fb212b3d09eafab0af32f72`; intermediate WordReplacements.kt `17d9c97a1e0ffc24d1c14a782a19af7c7fb8d48e181b429c7e759063e79c5d10` vs previous extraction `59c527cae0125e78f76367364930d80ac36bfb47ecdb0997320e09846107ab80`; WordsUndo pure extraction `a66e49dcb67bcfb1fbeac00913367558ddb211686d4d8a3b1d3b426b456632e2` vs renamed `9a1eeb78ac95fad1bf2a48f162cb0f117826d2d9625b44b87e5b8b178082c428`; replay `fbd48ef83c5144d7d4549f57fa29b1a563cddc7231b27e93c001417fc43b8018`. Reuse exact field encoder from cycle40 for all three formats, same per-unit escaping, separators, raw fields, header and row order. Public escape and decode contract unchanged. 67,744 exact three-codec output sets (5,814,063 output UTF16 units), actual decode subset with malformed/empty/capped cases. Two scoped builder/field join obligations UNSAT +1 omitted delimiter negative SAT (`words_shared_escape.smt2`), code-unit escaping proof retained from `dictation_store_codec.smt2`.

| Encode | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 10 replacements literal | 1,251 | 849 | 1,471 / 911 |
| 10 replacements escaped | 3,965 | 1,184 | 7,351 / 1,030 |
| 10 Undo literal | 1,545 | 1,223 | 1,047 / 1,047 |
| 10 Undo escaped | 4,940 | 1,617 | 9,650 / 1,810 |
| 100 replacements literal | 10,182 | 7,108 | 12,771 / 6,595 |
| 100 replacements escaped | 36,652 | 12,036 | 76,771 / 12,419 |
| 100 Undo literal | 12,403 | 10,208 | 12,344 / 12,344 |
| 100 Undo escaped | 48,852 | 16,690 | 93,596 / 14,044 |
| 1000 replacements literal | 97,838 | 72,275 | 156,287 / 92,967 |
| 1000 replacements escaped | 361,263 | 121,053 | 754,007 / 104,967 |
| 1000 Undo literal | 85,527 | 79,113 | 95,891 / 95,891 |
| 1000 Undo escaped | 344,049 | 125,716 | 707,831 / 108,391 |
| 1000 learned fixes literal (guard) | 99,797 | 100,311 | 100,823 / 100,823 |
| 1000 learned fixes escaped (guard) | 154,032 | 154,931 | 186,567 / 186,567 |

2,000/400/36 calls/round. 1.08–3.35× custom/Undo encode; escaped 1000-record allocations ~85–86% lower; existing learned-fix encoding essentially unchanged (~1% CPU variance), no speed claim. Reproduce isolated cycle50 `f7426158` vs `919e076c` using final `scripts/own/verify/words-shared-escape.sh`.

### Cycle 51: streamed first-valid replacement preference decode

- Actual final WordReplacements.kt `263d83c108c220961543604fe5560d362609087197f6174bad83022ea86ceee3`, previous renamed source `e9721c052f79b64c7e746e39458c2e840987cce14e4363a3992472f033aea5a6`, replay `e1fe8fd37cd9d44cc0d8621a290c44d220a9735d57ffce0a1057298eb4854570`; actual shared codec and WordsText as preceding source. A valid row still requires exactly one tab; delimiter lookahead remains at the first next tab across malformed rows, exhausted tabs/cap cannot yield a new valid record. Clean/intrinsic/duplicate/cap order preserved by same validator; no outer line or raw record list. 218,656 exact decoded+re-encoded result sets (275,642 retained entries), all UTF16 field positions, malformed/escaped/duplicate/first-valid/cap. Three bounded delimiter-mask/cap obligations UNSAT +1 extra-tab negative SAT (`custom_replacement_decode.smt2`). Initial streaming+line copy regressed small workload, refined to direct delimiter lookahead and no raw object; final small-literal essentially unchanged CPU, others improved.

| Decode | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 10 literal | 7,416 | 7,468 | 3,945 / 1,881 |
| 10 escaped | 3,508 | 2,933 | 5,673 / 3,577 |
| 10 mixed | 1,672 | 1,360 | 3,495 / 1,423 |
| 100 literal | 22,130 | 19,164 | 41,345 / 19,553 |
| 100 escaped | 33,382 | 28,789 | 59,537 / 37,521 |
| 100 mixed | 17,317 | 14,675 | 36,567 / 14,567 |
| 1000 literal | 214,880 | 190,815 | 412,896 / 191,512 |
| 1000 escaped | 329,934 | 282,308 | 603,468 / 374,219 |
| 1000 mixed | 179,261 | 153,422 | 367,208 / 143,664 |

1,000/200/36 calls/round. 10 literal near-flat CPU, other cases1.13–1.23×; 38–61% fewer allocations. Reproduce `scripts/own/verify/custom-replacement-decode.sh e9bca53a <fresh-SSD-output>`.

Final full production source hashes: `DictationFixes.kt` 6029345dc547fbb6e616000700b6abc2d63440a5f04872638b78524d223d69d3; `WordReplacements.kt` 263d83c108c220961543604fe5560d362609087197f6174bad83022ea86ceee3; `WordsStore.kt` e2a238a19a011c59dd736dfb3c5a26433b049d913dd6f274cfaefb6a6d9a406b; `WordsWriter.kt` dc21c8cd109535aa9d62af0b381b3b68a9955c902eed4a9d6497084ec02becc8. Same normal mandatory Android package gate applies.
