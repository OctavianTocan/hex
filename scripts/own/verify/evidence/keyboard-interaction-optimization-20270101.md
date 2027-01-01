# Measured editor anchors, punctuation and held-delete improvements

## Exact candidate

- Source `505f6bc4f353372e9d52cefd1d04ae1ecaf85daa`, ordinary build29979873, actual package `com.octaviantocan.hex`, minSDK29, all48 required native functions/callbacks present. Ordinary unsigned APK333968816 bytes, SHA256 `6fe8cc9160f7a0cb73bcf7478332ad219ca5878fea6f90c3b6aba3c94eec413a`. Candidate passed normal mandatory Android gate and includes four measured cycles below.

## Production checks

Four targeted actual-source keyboard editor helper cycles, mini-001 Ryzen 7 7735HS / Kotlin2.4.21 JRE21.0.12, same JVM processor cap2 and lowered priority, ThreadMXBean current-thread allocation, 12 warmups/nine alternating timed rounds, 30,000 calls per round. Synthetic text only, all 65,536 UTF16 code units incl malformed surrogates, Unicode/Latin/emoji/CJK/combining and paragraph/word boundaries, no actual editor/voice/device/application data, network capture or new data collection. Exact helper component results under this workload, not actual UI latency or Android framework BreakIterator parity. Existing platform BreakIterator and edit ownership/mutation logic unchanged.

### Cycle 56: direct editor-anchor suffix comparison

Actual source `EditorAnchors.kt` 871687b9688f0e28f9f50c2626033c159ea1b5ed43d2bcaee41e01d29582ffea, previous renamed 96c6d67eb8d4a43c7d3f85f2ce0c7df2b2814add5d455688bd90563510af7767, replay 563d099f9ae02d4fb07c8d58253a3915c634e65fce18e16af8b236bf76a81824. Same null/short/equal64 behavior, exact 64-code-unit suffix for long anchors. Initially direct slice comparison was slower at 64; restored full equality when both are exactly64. Actual 211,072 anchor comparisons +20,000 press decisions incl equal suffix, mismatches, null, timer boundaries, random state and Unicode. Scoped suffix index bounds UNSAT +1 off-by-one negative SAT (`editor_interaction.smt2`).

| Anchor window | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 16 | 27 | 28 | 0 / 0 |
| 64 | 31 | 29 | 50 / 0 |
| 96 | 65 | 31 | 397 / 0 |
| 256 | 72 | 30 | 397 / 0 |
| 1000 | 72 | 31 | 397 / 0 |

Actual long anchor comparison ~2.08–2.41× with eliminated intermediate copies, short near-flat. Original anchor ownership/selection lifecycle unchanged. Reproduce both cycles56–57 on isolated `d907880d` vs baseline `c713bec1` with `scripts/own/verify/editor-interaction.sh`.

### Cycle 57: direct punctuation/quote scan

Actual `SpaceRules.kt` 19e116e4d35d618e6d0f28c58264a9a079af53083aa3f98f01afd9bcbaa187c3, previous renamed bab6016ebc8e7707bbd97000578fa418280f2cb86e6e48b27a0598dd9f082622, same replay above. Keep exact lowercase URI scheme check (not inferred ASCII-only), original whitespace/letter/digit/invalid token and case-insensitive www rules. Quote scan one reverse pass stops at newline and uses parity and balance, no intermediate paragraph substring or repeated count scans. 1,484,600 exact punctuation and185,575 quote decisions. Scoped token-bound and quote fold obligations UNSAT +1 missing-decrement negative SAT (`editor_interaction.smt2`).

| Context / helper | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 12 punctuation | 41 | 44 | 31 / 0 |
| 64 punctuation | 48 | 44 | 73 / 6 |
| 256 punctuation | 47 | 43 | 73 / 6 |
| 1000 punctuation | 48 | 44 | 73 / 6 |
| 12 quote | 40 | 26 | 104 / 0 |
| 64 quote | 63 | 61 | 215 / 0 |
| 256 quote | 191 | 178 | 651 / 0 |
| 1000 quote | 783 | 623 | 2330 / 0 |

Quote component1.02–1.53×, allocation eliminated; punctuation short +3ns and allocation eliminated, longer~1.08–1.09× with ~92% less allocation. No punctuation output policy changed.

### Cycle 58: bounded replacement-anchor context

Actual complete `EditorWord.kt` 7fe64eb23e94f6a552ade211de83ed99393a7de8eeb3c98d140c1c2c4cab9bab; actual pure `EditorWord` excerpt bdd12fc1896d839a0193adb06937414c5fe05a5c518d6f92fe7b99f8e35e8299, prior e652767a1d09bf5790ec7de5b2e24d43e7aee4dbab730b82800d54fc1549b077, exact `TypingWord.MAX_LENGTH` excerpt 77ecb59c3df69159f85c6c5e4cf5c418abd21c67852a615e0ebde0117f4fccae, replay f714ce116458e4d43b0bd230fcfbd84e223113b837cc0ed8520b0a630ed9a439. Direct bounded context substrings and trimmed-space character indices; exact actual caret/start/spelling/left/right anchor and pick written/advance/inserted/caret results. 1,813,004 exact anchor or inspection decisions +2,179,130 exact pick decisions, all UTF16, invalid caret, clipped windows, min/max length and punctuation/quote/suffix boundaries. Scoped bounded substring algebra UNSAT +1 missing clamp SAT (`editor_word_window.smt2`). Android surrounding-context acquisition and composing/replacement readback transaction untouched. Reproduce `114201a8` vs `c713bec1` with `scripts/own/verify/editor-word.sh`.

| Window / helper | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 8 at | 149 | 152 | 212 / 212 |
| 8 inspection | 104 | 87 | 221 / 161 |
| 48 at | 118 | 118 | 349 / 325 |
| 48 inspection | 123 | 101 | 337 / 235 |
| 96 at | 140 | 124 | 575 / 403 |
| 96 inspection | 147 | 119 | 562 / 333 |

Actual typical inspection ~1.20–1.23×, ~27–41% allocation lower; small direct anchor +3ns negligible and same allocation. Large at helper1.14× and30% less allocation.

### Cycle 59: held-delete scans only the nearest complete word

Actual complete `DeleteSlide.kt` c44f7c152ca528bf69d34f7d76f83d23665ef5324d4f68fda0dad6568b8e4cd9, actual production `KeyboardEngine.kt` 82bcda1d681b0f199b36228807f9234eca409c3ff5be549f02d972f7db71d177, pure segmentation excerpt 37b8ce0947326f47be8c1a1ba56235b972869ef065210d2f95b57c28429cee42, prior 58037a2d33ceb59d1d18937b31100efc194b7d5e8494e3fff89942d8adf33447, replay 01736fbacd7ff74597bfb7da11bb2cfc65f1d690a0d2203a0114b9c0afe141c2. Both full slide array and new nearest length call exact same wordStart implementation. Actual held-delete production caller consumes the nearest length instead of computing/allocation every preceding word in 2000 UTF16 read. Same zero/empty, same secure/key event/connection/selection guards and edit operation, no change to whole-field/vertical/horizontal/reversed/cancel behavior. 302,192 exact first lengths and full cumulative arrays +1,792 exact word-snap/normal track arrays via actual unchanged BreakIterator, including malformed, emoji, RTL/CJK/combining and truncated windows. Scoped projection/bounds UNSAT +1 farther-boundary negative SAT (`held_delete_length.smt2`). Reproduce isolated `0f7207dd` vs `c713bec1` with `scripts/own/verify/held-delete-length.sh`.

| Held-delete window | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 8 | 49 | 35 | 80 / 0 |
| 32 | 286 | 51 | 96 / 0 |
| 96 | 847 | 50 | 308 / 0 |
| 512 | 4594 | 50 | 2774 / 0 |
| 2000 | 21345 | 58 | 10878 / 0 |

Actual pure nearest-word helper ~1.38× to371.21× as prior longer prefix grows, allocation eliminated. This is not a claim about entire IME delete pipeline, Android on-device latency, or words/second. No optional physical or broad application tests performed.
