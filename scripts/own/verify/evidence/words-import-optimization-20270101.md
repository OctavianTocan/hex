# Measured Unicode vocabulary text validation and words-file import

## Exact candidate

- Source `f6cdad82e5c8c95b806ba126a393e7e8bb99087e`, ordinary build29979837, actual package `com.octaviantocan.hex`, minSDK29, all48 required native functions/callbacks present. Ordinary unsigned APK333969716 bytes, SHA256 `751c88543d69a75e1b0617e83b5da4681a0c70dc727c69af4625760f7878dba1`. Candidate passed normal mandatory Android gate and includes four measured cycles below.

## Production checks

Targeted actual pure words-file text validation and import code on mini-001 AMD Ryzen 7 7735HS, Kotlin 2.4.21 / JRE21.0.12, processor cap2/lowered priority, ThreadMXBean current-thread allocation, eight warmups/nine alternating timed rounds. Synthetic deterministic inputs only: no preference access, real vocabulary, user text, audio, phone or model. Actual host component timing, not whole-app typing/voice quality.

### Cycle 44: exact Unicode code-point validators without Java streams

- Actual intermediate WordsText.kt `9f0883cea92650607abe17f5ee1a79a4e12297311d2f32cdb4d0fc6228ffcbdb`, previous renamed source `6c54088ff9ec01502a235f76c75417e6822bd03c7458ef880ad4c1d4d36260a9`, replay `2794177c1fb5cc800a5c0429c475cb474f34afd6fa7c75f85088331f832369a8`. Same Unicode categories, controlled white/hidden characters, malformed surrogate cursor; direct inline stream predicate equivalent, no stream allocations. Initial direct term-key loop regressed CPU and was reverted; actual final termKey stays exact original. 1,136,166 input groups ×4 identical predicates (every code point, mixed/malformed/long);97,972 exact term keys. Two local UTF16 cursor width/range obligations UNSAT +1 lone-surrogate negative SAT (`words_codepoints.smt2`).

| 4 validators | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 8-code-unit | 366 | 108 | 560 / 0 |
| 32 | 524 | 341 | 368 / 0 |
| 128 | 1,796 | 1,194 | 368 / 0 |
| 1024 | 13,202 | 8,918 | 368 / 0 |

20,000/10,000/4,000/1,000 calls/round. 1.48–3.39× actual validator bundle, zero allocations on measured host; no termKey speed claim. Reproduce isolated cycle44 `826a6efe`, `scripts/own/verify/words-codepoints.sh 08854fda <fresh-SSD-output>`.

### Cycle 45: exact clean NFC line reuse

- Actual intermediate/final WordsText.kt `3008ad453291c0c02d4004fd2bf5f7db4be6d240261b3e88f7fe2b1727ae86b4`, previous renamed source `c130906dedbf4796913708edc47b01317b0ca4e353bddc90f1e9e314eee93e6a`, replay `9eeb187325923d8772b44a8dc768d75e27b33278e0fcc9e58555ae676dff0096`. Same NFC and exact Unicode whitespace rules/code-point cursor. Preserve already canonical text, first noncanonical whitespace run lazily materializes prefix; trailing run excluded. 316,365 exact NFC cleaned lines/2,473,311 output UTF16 units, all UTF16 units, supplementary/malformed/decomposed and specified whitespace pairs/triples, long inputs. Two scoped run-state obligations UNSAT +1 leading separator negative SAT (`words_line_clean.smt2`).

| Line | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 8 clean | 118 | 69 | 133 / 16 |
| 8 dirty | 205 | 187 | 159 / 84 |
| 32 clean | 249 | 142 | 230 / 2 |
| 32 dirty | 266 | 217 | 273 / 140 |
| 128 clean | 780 | 454 | 650 / 0 |
| 128 dirty | 820 | 679 | 751 / 358 |
| 1024 clean | 5,890 | 3,461 | 4,586 / 0 |
| 1024 dirty | 6,150 | 4,704 | 5,205 / 2,391 |

20,000/10,000/4,000/1,000 calls/round. Clean1.70–1.76×, dirty1.10–1.31×/48–54% lower allocation. Reproduce `scripts/own/verify/words-line-clean.sh 826a6efe <fresh-SSD-output>` at isolated cycle45.

### Cycle 46: ordered phone import merge without repeated list scans

- Final actual WordsMerge.kt `5eb70bd8ab2b28bdac3a1a7c79810e78c80ef3b567eb664265e2ced4c1ac91b3`, previous renamed source `980af9ef0fe02fe0a9bb2fe8f78d582ad0a3bc825f17e5ed90eba4e62da9c3c4`, replay `9eefabafc41b3bfe17c13163d330b25ab63dbf8aded35d1b94d3e99590ec92ce`; actual shared WordsText hash as45, WordsReader 08a4fec2b74f601f7241a44571bd76b4fb553bd468271df656231662ee035a7a, StrictJson 5403159404a964ffd96bedece49ac21d86ba319f6800bb1d8fbfb3b1a1bdf622, WordReplacements 2d83442ae4aea86a9f368bca073d4727f7d53f39361be74ad160320840249e96. Same before lists, local term key membership and first existing replacement index; appending adds map entry, changing output retains original heard key, initial duplicates still target first. Direct file-order stream explicit replacements then nested sounds-like, exact blank/duplicate/limit and choice behavior. Same counters, conflict and skipped paths. 2,218 exact complete results incl13,504 clashes,32,666 skipped; initial duplicates/caps/toggles/file order/useTheirs. Three scoped first-key/order obligations UNSAT +1 duplicate negative SAT (`words_import_merge.smt2`).

| Synthetic clash-heavy load | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 10 records | 23,219 | 9,624 | 37,447 / 12,495 |
| 100 | 1,217,881 | 51,837 | 1,289,102 / 121,282 |
| 1000 | 28,566,114 | 254,287 | 1,398,767 / 348,653 |

1,000/60/6 calls per round. Pure merge2.41–112.34×, allocation down67–91% in these fixtures. No claim about end-to-end file IO or rendered UI. Reproduce `scripts/own/verify/words-import-merge.sh d122913f <fresh-SSD-output>`.

### Cycle 47: strict Undo record decoder without temporary split lists

- Actual pure WordsUndo extraction `d7df2cae467951499db0c07ad2721b235a9b3cf85ab1f7a5ed9431b9ba19616f`, previous renamed source `0d2e8dda094a013dba625b2780bd12eb628429981aad513db070e4247324da85`, replay `a277cde0bf7bb60cad8b1c6c56c86c361f028c37cb615d0a5af4ebb7d43b0797`, final complete WordsStore.kt `f04aac419ec3cb0a7728e30b6e859bb354c469b7bd3d1945f61055fbcb6261b7`; same dependencies as46. Exact header on/off, term/replacement tagged fields, unescape, ordering and strict all-or-nothing refusal on malformed/extra/empty/trailing row. No Android preferences touched: actual pure class extraction only. 286,404 exact old/new decoded and re-encoded outcomes (198,819 accepted), all UTF16 row positions incl malformed halves, escaped/empty fields, strict header/trailing. Two local delimiter/tag obligations UNSAT +1 ignored-empty-row negative SAT (`words_import_undo.smt2`).

| Undo replacements plus up to100 terms | Old ns/op | Candidate ns/op | Old/new bytes/op |
| --- | ---: | ---: | ---: |
| 10 literal | 2,982 | 1,705 | 7,593 / 3,105 |
| 10 escaped | 3,065 | 2,273 | 10,640 / 6,657 |
| 100 literal | 16,703 | 9,062 | 70,848 / 31,664 |
| 100 escaped | 30,037 | 21,338 | 108,672 / 69,488 |
| 1000 literal | 101,187 | 57,971 | 431,131 / 217,987 |
| 1000 escaped | 203,688 | 149,941 | 699,744 / 486,600 |

2,000/400/36 calls/round. 1.35–1.84× and 30–59% fewer allocations. Existing settings/Undo persistence itself unchanged. Reproduce `scripts/own/verify/words-import-undo.sh c92d36f3 <fresh-SSD-output>`.

Final full production source hashes: `WordsText.kt` 3008ad453291c0c02d4004fd2bf5f7db4be6d240261b3e88f7fe2b1727ae86b4; `WordsMerge.kt` 5eb70bd8ab2b28bdac3a1a7c79810e78c80ef3b567eb664265e2ced4c1ac91b3; `WordsStore.kt` f04aac419ec3cb0a7728e30b6e859bb354c469b7bd3d1945f61055fbcb6261b7. Same normal mandatory Android package gate applies.
