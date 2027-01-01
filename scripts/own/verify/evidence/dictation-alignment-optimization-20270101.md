# Measured dictation learning alignment and whole-word replacement

## Exact candidate

- Source `72d42593d825fbb8a32023b47295db8845cc4e3c`, ordinary build29979817, actual package `com.octaviantocan.hex`, minSDK29, all48 required native functions/callbacks present. Ordinary unsigned APK333970076 bytes, SHA256 `de08c2a30c836e4d12c8b2b43b49d238fc604c43a8d86bcb50aa5635e306d19e`. Candidate passed normal mandatory Android gate and includes four retained measured cycles below.

## Production checks

Targeted actual pure dictation alignment and learned-fix components on mini-001 AMD Ryzen 7 7735HS, Kotlin 2.4.21 JRE21.0.12, ThreadMXBean current-thread allocation, eight warmups/nine alternating timed rounds. Cycle36 used the ordinary host CPU configuration, subsequent cycle37 was processor-capped2 and lowered priority. Deterministic synthetic lists/strings/records only. No preferences, real typed text, microphone, mobile device, inference model or outgoing content. Actual host component timing, not end-to-end voice accuracy or typing latency.

### Cycle 36: bounded lossless short word-alignment table

- Actual production `DictationEdits.kt` SHA256 `63715d18339dce00293a359a3aea91296fa6863eaa8c863d8d4cefc6fc6fdd99`, previous renamed source `6e1c89989f4ddeb19a2cb25143f21b86a8167878c9eb2712c470fa15576f0ba9`, replay `e9a008ea0e975ce5aae2c71d472732dca943c7a4b2cb44e88187c5d452358df5`. Long product guard on actual trimmed lengths prevents overflow; eligible product≤250000 implies min(n,m)≤500, table length≤500002. Short score is lossless, flat row indexing preserves exact recurrence, equal-match and stable backtrack tie. 16,072 exact hunk lists/80,559 ranges, including empty, trim edges, repeated ties, 1×250000/500×500 exact budget and over-budget fallback; 600 classifier and 600 redictation output/pair/kept-run comparisons. Four abstract bounds/recurrence obligations UNSAT +1 signed-byte overflow negative SAT (`dictation_word_diff_table.smt2`).

| Alignment | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 10-word (9,900 calls/round) | 386 | 230 | 550 / 328 |
| 40-word (3,900) | 10,769 | 6,055 | 6,286 / 3,011 |
| 100-word (1,950) | 64,254 | 29,806 | 39,511 / 19,330 |
| 400-word (80) | 998,919 | 407,682 | 637,857 / 317,312 |

1.68–2.45× actual alignment speed, ~40–51% lower allocation. Reproduce isolated cycle36 `scripts/own/verify/dictation-word-diff.sh 5f3d1109 <fresh-SSD-output>`.

### Cycle 37: per-merge exact learned-fix index and kept-only path

- Actual pure production extraction at cycle37 `65c9e054dcf5b50195af838bb7979d3d9fa133f14f7bfd76d0b415597a60a42b`, previous renamed source `246842b1c65838042461fde5b6a4aca39e6424109a03d7a1df6c9c384ee3e8cb`, actual scanner SHA as cycle36, VocabularySpelling dependency `6a620e3d373971cd142b75c28b365549b79cd89ff3a49efd5f7d4a49dfd5d30e`, replay `cb2d1592cf552dee7daa2dedf0f7678e6e6ebfcb5e9d585f25951c1e28b75b9c`. Production file at intermediate cycle37 `f6555dc33c2a89f67ff39177171e2e40f6da7da86e651e4e196efc33d7032785`. Exact first-index tuple lookup, actual stored keys after trim/normalization (reindex if unusual normalization changes), no persistent cache. Pair keys computed once, extend-prefix checked only for relevant raw change; no-pair kept-only path independently normalizes and matches exact run. Existing disable, first match, casing, contradiction, cap/eviction and store encoding unchanged. 2,278 exact old/new full merge, learned, applied and encoded comparison sets (62,420 resulting records), duplicate/order/disabled, keep/reverse/extension, Unicode, malformed and eviction fixtures. Four abstract first-index/contradiction obligations UNSAT +1 last-duplicate negative SAT (`dictation_fix_merge_index.smt2`). Three initial variants had small no-pair timing regression and were refined, retained final measured split path.

| Merge | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 10 records,0 pairs | 4,747 | 4,518 | 13,017 / 6,385 |
| 10 records,1 pair | 9,867 | 5,731 | 28,702 / 9,481 |
| 10 records,6 pairs | 46,225 | 7,381 | 143,666 / 20,033 |
| 100 records,0 pairs | 44,941 | 22,887 | 150,545 / 62,889 |
| 100 records,1 pair | 109,202 | 28,864 | 331,209 / 79,214 |
| 100 records,6 pairs | 423,048 | 35,297 | 1,272,950 / 90,113 |
| 1000 records,0 pairs | 484,390 | 241,909 | 1,529,328 / 635,272 |
| 1000 records,1 pair | 1,276,084 | 440,589 | 3,484,091 / 901,621 |
| 1000 records,6 pairs | 4,186,139 | 464,574 | 12,632,473 / 913,831 |

1,000/200/24 calls/round for 10/100/1000 records respectively. Small no-pair CPU essentially flat, 51% allocation reduction; edited 1.72–11.99× speed and substantial allocation reductions; no claims about real user correction accuracy. Reproduce scoped cycle37 `scripts/own/verify/dictation-fix-merge.sh 8c6bc4f7 <fresh-SSD-output>` at isolated measured source `b302f165`.

### Cycle 38: one normalized replacement window, direct gap checks and lazy output

- Actual pure production extraction at cycle38 `0a33125ac5afb8aae5f476587492cc411bc9183177cabc744d99de55c015b983`, previous renamed source `dcf1aff9dc215d442e5e085cea4f98f61d856171cd43a5aa7a6803de039b6821`, actual scanner SHA as cycle36, VocabularySpelling dependency as cycle37, replay `a1f36fe7b63ae3e5fae2cabd29ed683017755d43c547762f8dc17e7b119c8867`. Exact longest eligible whole-word replace, direct nonempty ASCII space/tab gap checks, local once-only normalized tokens, reuse of lookup window and lazy output allocation when a match exists. Same boundary/joiner/mark/case constraints; no changed store or transcript retained. 14,480 exact replacement and14,480 learned-apply output pairs,2,392,304 output UTF16 units including duplicates, longest choice, malformed/Unicode/empty, embedded punctuation/whitespace, multiword and no match. Three abstract prefix/unchanged-length obligations UNSAT +1 ignored-gap negative SAT (`dictation_replace_windows.smt2`).

| Words / hit | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 10 / no | 4,398 | 1,726 | 9,576 / 1,339 |
| 10 / yes | 3,820 | 2,424 | 8,965 / 2,515 |
| 40 / no | 13,419 | 4,548 | 39,387 / 4,995 |
| 40 / yes | 12,991 | 5,772 | 37,376 / 8,528 |
| 100 / no | 30,113 | 9,939 | 97,835 / 11,949 |
| 100 / yes | 30,970 | 12,883 | 92,453 / 20,440 |
| 400 / no | 116,117 | 37,556 | 394,053 / 48,561 |
| 400 / yes | 118,155 | 49,303 | 373,417 / 81,426 |

6,000/3,000/1,500/400 calls/round. Actual host component 1.58–3.09× speed, 71–88% lower allocations. Reproduce isolated cycle38 source `6d4308f6` vs `b302f165` with final `scripts/own/verify/dictation-replace.sh` (exact actual source hashes above).

### Cycle 39: direct normalized phrase key from the existing scanner

- Final actual production `DictationEdits.kt` SHA256 `ba1aa4b6493906aae37bf3707f296763777aac378f0623425c25c0bfb47c0c34`, exact previous renamed source `c4f5ac5c1b89fb0fcb1cf052d784343c7605485485b0e91fc52e20018073dc1b`, replay `968b776a8b0b495e9bf5b0cd5e75c89a5db8d53c7de27bb401f9d4503323d239`. Same scanner and key lowercasing/apostrophe behavior and single-space join; first word needs no collection or builder, more words use lazy builder. 218,644 exact phrase keys (1,479,309 normalized UTF16 code units), all UTF16 units, malformed/mark/apostrophe, locale/context and long inputs. Two scoped lazy join representation obligations UNSAT +1 missing-separator negative SAT (`dictation_phrase_key.smt2`). No private cache beyond call.

| Key length | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 8-code-unit (20,000 calls/round) | 249 | 207 | 435 / 281 |
| 24-code-unit (10,000) | 554 | 492 | 918 / 702 |
| 128-code-unit (4,000) | 2,425 | 2,129 | 4,220 / 3,518 |
| 1,024-code-unit (1,000) | 18,473 | 16,308 | 33,185 / 27,686 |

1.13–1.20× actual key normalization and 17–35% lower allocation. Reproduce `scripts/own/verify/dictation-phrase-key.sh 6d4308f6 <fresh-SSD-output>`.

Final full production source hashes: `DictationEdits.kt` ba1aa4b6493906aae37bf3707f296763777aac378f0623425c25c0bfb47c0c34; `DictationFixes.kt` 2567671103f5f03bc1659942fbc50ae3874e035ae1c270dbd901d6048276c0e1. Cycle38 and39 separately validated actual intermediate/full source; same Android package mandatory gate for all callers.
